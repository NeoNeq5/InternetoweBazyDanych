package pl.pwr.transit.transit.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pl.pwr.transit.transit.entity.RouteShape;
import pl.pwr.transit.transit.repository.GtfsImportRepository;
import pl.pwr.transit.transit.repository.RouteShapeRepository;
import pl.pwr.transit.transit.repository.TripRepository;
import pl.pwr.transit.transit.vehicles.RouteDirectionMatcher;
import pl.pwr.transit.transit.vehicles.RouteDirectionMatcher.Point;
import pl.pwr.transit.transit.vehicles.RouteDirectionMatcher.Polyline;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Resolves a live vehicle's direction of travel on its line and that direction's terminus,
 * using route shapes and trip headsigns from the GTFS import (cached in memory).
 */
@Component
public class VehicleDirectionResolver {

    private static final Logger log = LoggerFactory.getLogger(VehicleDirectionResolver.class);
    private static final TypeReference<List<List<Double>>> POINTS_TYPE = new TypeReference<>() {
    };
    private final GtfsImportRepository gtfsImportRepository;
    private final RouteShapeRepository routeShapeRepository;
    private final TripRepository tripRepository;
    private final ObjectMapper objectMapper;

    private volatile Snapshot snapshot;

    public VehicleDirectionResolver(
            GtfsImportRepository gtfsImportRepository,
            RouteShapeRepository routeShapeRepository,
            TripRepository tripRepository,
            ObjectMapper objectMapper
    ) {
        this.gtfsImportRepository = gtfsImportRepository;
        this.routeShapeRepository = routeShapeRepository;
        this.tripRepository = tripRepository;
        this.objectMapper = objectMapper;
    }

    /** Direction of {@code routeId} the vehicle moved forward along from {@code previous} to {@code current}. */
    public Optional<Short> resolveDirection(String routeId, Point previous, Point current) {
        Map<Short, Polyline> shapes = snapshot().shapes().get(routeId);
        if (shapes == null || shapes.isEmpty()) {
            return Optional.empty();
        }
        return RouteDirectionMatcher.match(shapes, previous, current);
    }

    /** Most common trip headsign (terminus) of the route's direction, or {@code null} when unknown. */
    public String headsign(String routeId, short directionId) {
        Map<Short, String> byDirection = snapshot().headsigns().get(routeId);
        return byDirection == null ? null : byDirection.get(directionId);
    }

    /** Reloads cached shapes and headsigns when a newer GTFS import has finished; call once per poll. */
    public synchronized void refreshIfImported() {
        Long latestImportId = gtfsImportRepository.findLatestSuccessfulImportId();
        Snapshot current = snapshot;
        if (current == null || !Objects.equals(current.importId(), latestImportId)) {
            snapshot = load(latestImportId);
        }
    }

    private Snapshot snapshot() {
        Snapshot current = snapshot;
        if (current == null) {
            refreshIfImported();
            current = snapshot;
        }
        return current;
    }

    private Snapshot load(Long importId) {
        Map<String, Map<Short, Polyline>> shapes = new HashMap<>();
        for (RouteShape shape : routeShapeRepository.findAll()) {
            try {
                List<List<Double>> points = objectMapper.readValue(shape.getPointsJson(), POINTS_TYPE);
                if (points.size() >= 2) {
                    shapes.computeIfAbsent(shape.getRouteId(), ignored -> new HashMap<>())
                            .put(shape.getDirectionId(), Polyline.of(points));
                }
            } catch (RuntimeException ex) {
                log.warn("Skipping unreadable shape of route {} direction {}: {}",
                        shape.getRouteId(), shape.getDirectionId(), ex.getMessage());
            }
        }

        Map<String, Map<Short, String>> headsigns = new HashMap<>();
        for (Object[] row : tripRepository.findMainHeadsigns("")) {
            headsigns.computeIfAbsent(String.valueOf(row[0]), ignored -> new HashMap<>())
                    .put(((Number) row[1]).shortValue(), String.valueOf(row[2]));
        }
        log.info("Loaded {} route shapes for vehicle directions (GTFS import #{})", shapes.size(), importId);
        return new Snapshot(importId, shapes, headsigns);
    }

    private record Snapshot(
            Long importId,
            Map<String, Map<Short, Polyline>> shapes,
            Map<String, Map<Short, String>> headsigns
    ) {
    }
}
