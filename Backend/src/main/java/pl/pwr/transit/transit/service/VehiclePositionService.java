package pl.pwr.transit.transit.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import pl.pwr.transit.config.VehiclePositionProperties;
import pl.pwr.transit.transit.entity.ActiveVehicle;
import pl.pwr.transit.transit.entity.Route;
import pl.pwr.transit.transit.entity.RouteStop;
import pl.pwr.transit.transit.entity.VehiclePosition;
import pl.pwr.transit.transit.entity.VehicleType;
import pl.pwr.transit.transit.repository.ActiveVehicleRepository;
import pl.pwr.transit.transit.repository.RouteRepository;
import pl.pwr.transit.transit.repository.RouteStopRepository;
import pl.pwr.transit.transit.repository.StopRepository;
import pl.pwr.transit.transit.repository.VehiclePositionRepository;
import pl.pwr.transit.transit.vehicles.HttpMpkVehicleClient;
import pl.pwr.transit.transit.vehicles.MpkVehiclePosition;
import pl.pwr.transit.transit.vehicles.RouteDirectionMatcher;
import pl.pwr.transit.transit.vehicles.RouteDirectionMatcher.Point;
import pl.pwr.transit.transit.web.dto.ActiveVehicleResponse;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class VehiclePositionService {

    private static final Logger log = LoggerFactory.getLogger(VehiclePositionService.class);
    private static final double COORD_EPSILON = 1e-6;
    /** How far back the GPS history is searched for a reference point to tell the direction. */
    private static final Duration DIRECTION_HISTORY = Duration.ofMinutes(3);
    /** Minimum distance from the reference point, so GPS jitter at a stop is not read as movement. */
    private static final double DIRECTION_MIN_MOVE_METERS = 20;

    private final HttpMpkVehicleClient vehicleClient;
    private final VehiclePositionProperties properties;
    private final RouteRepository routeRepository;
    private final StopRepository stopRepository;
    private final RouteStopRepository routeStopRepository;
    private final ActiveVehicleRepository activeVehicleRepository;
    private final VehiclePositionRepository vehiclePositionRepository;
    private final TransactionTemplate transactionTemplate;
    private final VehicleDirectionResolver directionResolver;

    public VehiclePositionService(
            HttpMpkVehicleClient vehicleClient,
            VehiclePositionProperties properties,
            RouteRepository routeRepository,
            StopRepository stopRepository,
            RouteStopRepository routeStopRepository,
            ActiveVehicleRepository activeVehicleRepository,
            VehiclePositionRepository vehiclePositionRepository,
            TransactionTemplate transactionTemplate,
            VehicleDirectionResolver directionResolver
    ) {
        this.vehicleClient = vehicleClient;
        this.properties = properties;
        this.routeRepository = routeRepository;
        this.stopRepository = stopRepository;
        this.routeStopRepository = routeStopRepository;
        this.activeVehicleRepository = activeVehicleRepository;
        this.vehiclePositionRepository = vehiclePositionRepository;
        this.transactionTemplate = transactionTemplate;
        this.directionResolver = directionResolver;
    }

    @Scheduled(
            fixedDelayString = "${transit.vehicles.poll-interval-ms:15000}",
            initialDelayString = "${transit.vehicles.initial-delay-ms:3000}"
    )
    public void pollPositions() {
        if (!properties.pollingEnabled()) {
            return;
        }
        try {
            int updated = refreshPositions();
            if (updated > 0) {
                log.debug("Refreshed {} active MPK vehicle positions", updated);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to refresh MPK vehicle positions: {}", ex.getMessage());
        }
    }

    public int refreshPositions() {
        List<Route> activeRoutes = routeRepository.findByActiveTrueOrderByShortNameAsc();
        if (activeRoutes.isEmpty()) {
            return 0;
        }

        directionResolver.refreshIfImported();
        List<MpkVehiclePosition> fetched = vehicleClient.fetchPositions(activeRoutes);
        Instant now = Instant.now();

        Map<RouteKey, Route> routesByTypeAndLine = new HashMap<>();
        Map<String, Route> routesByLine = new HashMap<>();
        for (Route route : activeRoutes) {
            String normalized = normalizeLine(route.getShortName());
            routesByTypeAndLine.put(new RouteKey(route.getVehicleType(), normalized), route);
            routesByLine.putIfAbsent(normalized, route);
        }

        Integer count = transactionTemplate.execute(status -> {
            Map<Long, ActiveVehicle> existingByCourse = new HashMap<>();
            for (ActiveVehicle existing : activeVehicleRepository.findAll()) {
                existingByCourse.put(existing.getMpkCourseId(), existing);
            }

            Map<Long, List<Point>> historyByCourse = new HashMap<>();
            for (VehiclePosition past : vehiclePositionRepository
                    .findByFetchedAtGreaterThanEqualOrderByMpkCourseIdAscFetchedAtDesc(now.minus(DIRECTION_HISTORY))) {
                historyByCourse.computeIfAbsent(past.getMpkCourseId(), ignored -> new ArrayList<>())
                        .add(new Point(past.getLat(), past.getLon()));
            }

            List<ActiveVehicle> toSaveActive = new ArrayList<>(fetched.size());
            List<VehiclePosition> toSaveHistory = new ArrayList<>();

            for (MpkVehiclePosition item : fetched) {
                String normalizedLine = normalizeLine(item.line());
                Route matchedRoute = routesByTypeAndLine.get(new RouteKey(item.vehicleType(), normalizedLine));
                if (matchedRoute == null) {
                    matchedRoute = routesByLine.get(normalizedLine);
                }

                String displayLine = matchedRoute != null ? matchedRoute.getShortName() : normalizedLine;
                VehicleType resolvedType = matchedRoute != null ? matchedRoute.getVehicleType() : item.vehicleType();
                Route routeRef = matchedRoute != null ? routeRepository.getReferenceById(matchedRoute.getId()) : null;

                ActiveVehicle active = existingByCourse.get(item.courseId());
                boolean moved = active == null
                        || Math.abs(active.getLat() - item.lat()) > COORD_EPSILON
                        || Math.abs(active.getLon() - item.lon()) > COORD_EPSILON;

                Short directionId = resolveDirection(
                        matchedRoute,
                        active,
                        historyByCourse.getOrDefault(item.courseId(), List.of()),
                        new Point(item.lat(), item.lon())
                );

                if (active == null) {
                    active = new ActiveVehicle();
                    active.setMpkCourseId(item.courseId());
                }
                active.setDirectionId(directionId);
                active.setHeadsign(directionId == null || matchedRoute == null
                        ? null
                        : directionResolver.headsign(matchedRoute.getId(), directionId));
                active.setLine(displayLine);
                active.setVehicleType(resolvedType);
                active.setLat(item.lat());
                active.setLon(item.lon());
                active.setRoute(routeRef);
                active.setUpdatedAt(now);
                toSaveActive.add(active);

                if (moved) {
                    VehiclePosition snapshot = new VehiclePosition();
                    snapshot.setMpkCourseId(item.courseId());
                    snapshot.setLine(displayLine);
                    snapshot.setVehicleType(resolvedType);
                    snapshot.setLat(item.lat());
                    snapshot.setLon(item.lon());
                    snapshot.setRoute(routeRef);
                    snapshot.setFetchedAt(now);
                    toSaveHistory.add(snapshot);
                }
            }

            if (!toSaveActive.isEmpty()) {
                activeVehicleRepository.saveAll(toSaveActive);
            }
            if (!toSaveHistory.isEmpty()) {
                vehiclePositionRepository.saveAll(toSaveHistory);
            }

            long staleSeconds = Math.max(properties.staleAfterSeconds(), 30);
            activeVehicleRepository.deleteOlderThan(now.minusSeconds(staleSeconds));

            long retentionMinutes = Math.max(properties.historyRetentionMinutes(), 5);
            vehiclePositionRepository.deleteOlderThan(now.minus(retentionMinutes, ChronoUnit.MINUTES));

            return toSaveActive.size();
        });

        return count == null ? 0 : count;
    }

    @Transactional(readOnly = true)
    public List<ActiveVehicleResponse> findVehicles(String routeId, String stopId) {
        boolean hasRoute = routeId != null && !routeId.isBlank();
        boolean hasStop = stopId != null && !stopId.isBlank();

        List<ActiveVehicle> vehicles;
        if (hasRoute) {
            if (!routeRepository.existsById(routeId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Route not found: " + routeId);
            }
            vehicles = activeVehicleRepository.findByRouteIdOrderByMpkCourseIdAsc(routeId);
        } else if (hasStop) {
            List<String> stopIds = stopRepository.findGroupMemberIds(stopId);
            if (stopIds.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Stop not found: " + stopId);
            }
            Set<String> routeIds = new LinkedHashSet<>();
            for (RouteStop link : routeStopRepository.findByStopIdInOrderByRouteIdAscDirectionIdAsc(stopIds)) {
                routeIds.add(link.getRouteId());
            }
            if (routeIds.isEmpty()) {
                return List.of();
            }
            vehicles = activeVehicleRepository.findByRouteIdInOrderByLineAscMpkCourseIdAsc(routeIds);
        } else {
            vehicles = activeVehicleRepository.findAllByOrderByLineAscMpkCourseIdAsc();
        }

        return vehicles.stream()
                .map(ActiveVehicleResponse::from)
                .toList();
    }

    /**
     * Direction of travel on the line: from the newest past position at least
     * {@value #DIRECTION_MIN_MOVE_METERS} m away; when that does not tell (standing still, detour,
     * ambiguous loop) the previously known direction on the same route is kept.
     */
    private Short resolveDirection(Route route, ActiveVehicle existing, List<Point> historyNewestFirst, Point current) {
        if (route == null) {
            return null;
        }
        for (Point past : historyNewestFirst) {
            if (RouteDirectionMatcher.distanceMeters(past, current) >= DIRECTION_MIN_MOVE_METERS) {
                Optional<Short> matched = directionResolver.resolveDirection(route.getId(), past, current);
                if (matched.isPresent()) {
                    return matched.get();
                }
                break;
            }
        }
        boolean sameRoute = existing != null
                && existing.getRoute() != null
                && route.getId().equals(existing.getRoute().getId());
        return sameRoute ? existing.getDirectionId() : null;
    }

    private static String normalizeLine(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    }

    private record RouteKey(VehicleType type, String line) {
    }
}
