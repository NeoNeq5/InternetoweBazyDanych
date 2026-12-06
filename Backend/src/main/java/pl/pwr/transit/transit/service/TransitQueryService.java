package pl.pwr.transit.transit.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import pl.pwr.transit.transit.entity.Route;
import pl.pwr.transit.transit.entity.RouteShape;
import pl.pwr.transit.transit.entity.RouteStop;
import pl.pwr.transit.transit.entity.Stop;
import pl.pwr.transit.transit.entity.VehicleType;
import pl.pwr.transit.transit.repository.RouteRepository;
import pl.pwr.transit.transit.repository.RouteShapeRepository;
import pl.pwr.transit.transit.repository.RouteStopRepository;
import pl.pwr.transit.transit.repository.ServiceDateRepository;
import pl.pwr.transit.transit.repository.StopRepository;
import pl.pwr.transit.transit.repository.StopTimeRepository;
import pl.pwr.transit.transit.repository.TripRepository;
import pl.pwr.transit.transit.web.dto.DepartureResponse;
import pl.pwr.transit.transit.web.dto.RouteShapeResponse;
import pl.pwr.transit.transit.web.dto.StopResponse;
import pl.pwr.transit.transit.web.dto.StopRouteResponse;
import pl.pwr.transit.transit.web.dto.TripStopResponse;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TransitQueryService {

    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    /** How many days of departures, back and forward from today, a stop's timetable can be scrolled. */
    static final int DEPARTURE_WINDOW_DAYS = 7;
    private static final DateTimeFormatter SQL_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final TypeReference<List<List<Double>>> POINTS_TYPE = new TypeReference<>() {
    };

    private final StopRepository stopRepository;
    private final RouteRepository routeRepository;
    private final RouteShapeRepository routeShapeRepository;
    private final RouteStopRepository routeStopRepository;
    private final ServiceDateRepository serviceDateRepository;
    private final StopTimeRepository stopTimeRepository;
    private final TripRepository tripRepository;
    private final ObjectMapper objectMapper;

    public TransitQueryService(
            StopRepository stopRepository,
            RouteRepository routeRepository,
            RouteShapeRepository routeShapeRepository,
            RouteStopRepository routeStopRepository,
            ServiceDateRepository serviceDateRepository,
            StopTimeRepository stopTimeRepository,
            TripRepository tripRepository,
            ObjectMapper objectMapper
    ) {
        this.stopRepository = stopRepository;
        this.routeRepository = routeRepository;
        this.routeShapeRepository = routeShapeRepository;
        this.routeStopRepository = routeStopRepository;
        this.serviceDateRepository = serviceDateRepository;
        this.stopTimeRepository = stopTimeRepository;
        this.tripRepository = tripRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<Route> findActiveRoutes() {
        return routeRepository.findByActiveTrueOrderByShortNameAsc().stream()
                .sorted(routeDisplayOrder())
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Stop> findActiveStops() {
        return stopRepository.findActiveCanonicalStops();
    }

    @Transactional(readOnly = true)
    public List<RouteShapeResponse> routeShapes(String routeId) {
        if (!routeRepository.existsById(routeId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Route not found: " + routeId);
        }
        Map<Short, String> headsigns = new HashMap<>();
        for (Object[] row : tripRepository.findMainHeadsigns(routeId)) {
            headsigns.put(((Number) row[1]).shortValue(), String.valueOf(row[2]));
        }
        return routeShapeRepository.findByRouteIdOrderByDirectionIdAsc(routeId).stream()
                .map(shape -> toShapeResponse(shape, headsigns.get(shape.getDirectionId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StopRouteResponse> routesForStop(String stopId) {
        List<String> stopIds = requireStopGroup(stopId);
        List<RouteStop> links = routeStopRepository.findByStopIdInOrderByRouteIdAscDirectionIdAsc(stopIds);
        Map<String, List<RouteStop>> byRoute = new LinkedHashMap<>();
        for (RouteStop link : links) {
            byRoute.computeIfAbsent(link.getRouteId(), ignored -> new ArrayList<>()).add(link);
        }

        List<StopRouteResponse> result = new ArrayList<>();
        for (Map.Entry<String, List<RouteStop>> entry : byRoute.entrySet()) {
            Route route = routeRepository.findById(entry.getKey()).orElse(null);
            if (route == null || !route.isActive()) {
                continue;
            }
            // Merged poles may both serve a route; keep one option per direction.
            Map<Short, RouteStop> byDirection = new LinkedHashMap<>();
            for (RouteStop link : entry.getValue()) {
                byDirection.putIfAbsent(link.getDirectionId(), link);
            }
            List<StopRouteResponse.DirectionOption> directions = byDirection.values().stream()
                    .sorted(Comparator.comparing(RouteStop::getDirectionId))
                    .map(link -> new StopRouteResponse.DirectionOption(
                            link.getDirectionId(),
                            link.getHeadsign() == null || link.getHeadsign().isBlank()
                                    ? "Kierunek " + link.getDirectionId()
                                    : link.getHeadsign()
                    ))
                    .toList();
            result.add(new StopRouteResponse(
                    route.getId(),
                    route.getShortName(),
                    route.getLongName(),
                    route.getVehicleType(),
                    directions
            ));
        }
        result.sort(Comparator
                .comparing((StopRouteResponse item) -> item.vehicleType().name())
                .thenComparing(StopRouteResponse::shortName));
        return result;
    }

    @Transactional(readOnly = true)
    public List<StopResponse> stopsForRouteDirection(String routeId, short directionId) {
        if (!routeRepository.existsById(routeId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Route not found: " + routeId);
        }
        // Both merged poles can be on the route; list their canonical stop once.
        Set<String> seen = new HashSet<>();
        return routeStopRepository.findStopsByRouteAndDirection(routeId, directionId).stream()
                .filter(stop -> seen.add(stop.getId()))
                .map(StopResponse::from)
                .toList();
    }

    /**
     * Departures from a stop across the timetable window (today ± {@value #DEPARTURE_WINDOW_DAYS} days),
     * paginated with an opaque keyset cursor ({@code "<localEpochSecond>:<tripId>"}).
     * Without a cursor the page starts at "now"; {@code before} pages back in time, {@code after} forward.
     * The special cursor value {@code "now"} anchors the page at the current wall-clock time.
     * Results are always returned in ascending departure order.
     */
    @Transactional(readOnly = true)
    public List<DepartureResponse> departures(
            String stopId,
            String routeId,
            Short directionId,
            int limit,
            String before,
            String after
    ) {
        List<String> stopIds = requireStopGroup(stopId);
        boolean hasRoute = routeId != null && !routeId.isBlank();
        if (hasRoute && !routeRepository.existsById(routeId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Route not found: " + routeId);
        }
        boolean hasBefore = before != null && !before.isBlank();
        boolean hasAfter = after != null && !after.isBlank();
        if (hasBefore && hasAfter) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use either 'before' or 'after', not both");
        }

        LocalDateTime now = LocalDateTime.now(WARSAW).withNano(0);
        LocalDate today = now.toLocalDate();
        LocalDate serviceDay = resolveServiceDay(today);
        if (serviceDay == null) {
            return List.of();
        }
        // When today is missing from the feed, the timetable of serviceDay is shown as if it were today.
        long shiftDays = ChronoUnit.DAYS.between(today, serviceDay);

        DepartureCursor cursor = DepartureCursor.parse(hasBefore ? before : after, now);
        String cursorAt = cursor.at().plusDays(shiftDays).format(SQL_TIMESTAMP);
        int clampedLimit = Math.min(Math.max(limit, 1), 30);
        String routeFilter = hasRoute ? routeId : "";
        short directionFilter = hasRoute && directionId != null ? directionId : -1;
        LocalDate fromDate = serviceDay.minusDays(DEPARTURE_WINDOW_DAYS);
        LocalDate toDate = serviceDay.plusDays(DEPARTURE_WINDOW_DAYS);

        List<Object[]> rows;
        if (hasBefore) {
            rows = new ArrayList<>(stopTimeRepository.findDeparturesBefore(
                    stopIds,
                    routeFilter,
                    directionFilter,
                    fromDate,
                    toDate,
                    cursorAt,
                    cursor.tripId(),
                    clampedLimit
            ));
            Collections.reverse(rows);
        } else {
            rows = stopTimeRepository.findDeparturesAfter(
                    stopIds,
                    routeFilter,
                    directionFilter,
                    fromDate,
                    toDate,
                    cursorAt,
                    cursor.tripId(),
                    clampedLimit
            );
        }

        List<DepartureResponse> departures = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            LocalDate rowServiceDate = toLocalDate(row[0]).minusDays(shiftDays);
            Duration departure = toDuration(row[1]);
            String headsign = row[2] == null ? "" : String.valueOf(row[2]);
            String tripId = String.valueOf(row[3]);
            String rowRouteId = String.valueOf(row[4]);
            String routeShortName = String.valueOf(row[5]);
            VehicleType vehicleType = VehicleType.fromCode(String.valueOf(row[6]));
            short rowDirectionId = ((Number) row[7]).shortValue();
            LocalDateTime departureAt = rowServiceDate.atStartOfDay().plus(departure);
            departures.add(new DepartureResponse(
                    tripId,
                    rowRouteId,
                    routeShortName,
                    vehicleType,
                    rowDirectionId,
                    headsign,
                    formatClock(departure),
                    minutesBetween(now, departureAt),
                    rowServiceDate,
                    departureAt,
                    new DepartureCursor(departureAt, tripId).format()
            ));
        }
        return departures;
    }

    @Transactional(readOnly = true)
    public List<TripStopResponse> stopsForTrip(String tripId, LocalDate serviceDate) {
        if (!tripRepository.existsById(tripId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found: " + tripId);
        }

        LocalDateTime now = LocalDateTime.now(WARSAW).withNano(0);
        // Times are relative to the trip's service day; default to today.
        LocalDateTime dayStart = (serviceDate != null ? serviceDate : now.toLocalDate()).atStartOfDay();

        List<Object[]> rows = stopTimeRepository.findStopsForTrip(tripId);
        List<TripStopResponse> stops = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            int stopSequence = ((Number) row[0]).intValue();
            String stopId = String.valueOf(row[1]);
            String stopName = String.valueOf(row[2]);
            double lat = ((Number) row[3]).doubleValue();
            double lon = ((Number) row[4]).doubleValue();
            Duration arrival = toDuration(row[5]);
            Duration departure = toDuration(row[6]);
            long minutesUntil = minutesBetween(now, dayStart.plus(arrival));
            stops.add(new TripStopResponse(
                    stopSequence,
                    stopId,
                    stopName,
                    lat,
                    lon,
                    formatClock(arrival),
                    formatClock(departure),
                    minutesUntil
            ));
        }
        return stops;
    }

    private RouteShapeResponse toShapeResponse(RouteShape shape, String headsign) {
        String json = shape.getPointsJson();
        List<List<Double>> points = (json == null || json.isBlank())
                ? List.of()
                : objectMapper.readValue(json, POINTS_TYPE);
        return new RouteShapeResponse(shape.getDirectionId(), headsign, points);
    }

    private LocalDate resolveServiceDay(LocalDate today) {
        List<String> todayServices = serviceDateRepository.findServiceIdsByDate(today);
        if (!todayServices.isEmpty()) {
            return today;
        }
        List<LocalDate> dates = serviceDateRepository.findDistinctServiceDates();
        if (dates.isEmpty()) {
            return null;
        }
        // Prefer the closest date with the same day of week so weekdays never fall back to Sunday schedules.
        LocalDate sameWeekdayBefore = null;
        LocalDate sameWeekdayAfter = null;
        LocalDate latestBefore = null;
        LocalDate earliestAfter = null;
        for (LocalDate candidate : dates) {
            if (!candidate.isAfter(today)) {
                latestBefore = candidate;
                if (candidate.getDayOfWeek() == today.getDayOfWeek()) {
                    sameWeekdayBefore = candidate;
                }
            } else {
                if (earliestAfter == null) {
                    earliestAfter = candidate;
                }
                if (sameWeekdayAfter == null && candidate.getDayOfWeek() == today.getDayOfWeek()) {
                    sameWeekdayAfter = candidate;
                }
            }
        }
        if (sameWeekdayBefore != null) {
            return sameWeekdayBefore;
        }
        if (sameWeekdayAfter != null) {
            return sameWeekdayAfter;
        }
        return latestBefore != null ? latestBefore : earliestAfter;
    }

    /** Ids of all poles merged with {@code stopId} (see the {@code stop_groups} view); 404 when unknown. */
    private List<String> requireStopGroup(String stopId) {
        List<String> stopIds = stopRepository.findGroupMemberIds(stopId);
        if (stopIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Stop not found: " + stopId);
        }
        return stopIds;
    }

    private static Comparator<Route> routeDisplayOrder() {
        return Comparator
                .comparingInt((Route route) -> route.getVehicleType() == VehicleType.TRAM ? 0 : 1)
                .thenComparing(route -> naturalKey(route.getShortName()))
                .thenComparing(Route::getShortName);
    }

    private static String naturalKey(String shortName) {
        if (shortName.chars().allMatch(Character::isDigit)) {
            return String.format("%05d", Integer.parseInt(shortName));
        }
        return shortName;
    }

    private static LocalDate toLocalDate(Object value) {
        if (value instanceof LocalDate date) {
            return date;
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        return LocalDate.parse(String.valueOf(value));
    }

    private static Duration toDuration(Object value) {
        if (value instanceof Duration duration) {
            return duration;
        }
        if (value instanceof Number number) {
            return Duration.ofSeconds(number.longValue());
        }
        // org.postgresql.util.PGInterval is runtime-only; avoid a compile-time dependency.
        if (value.getClass().getName().equals("org.postgresql.util.PGInterval")) {
            try {
                long days = ((Number) value.getClass().getMethod("getDays").invoke(value)).longValue();
                long hours = ((Number) value.getClass().getMethod("getHours").invoke(value)).longValue();
                long minutes = ((Number) value.getClass().getMethod("getMinutes").invoke(value)).longValue();
                long seconds = ((Number) value.getClass().getMethod("getSeconds").invoke(value)).longValue();
                return Duration.ofSeconds(days * 86_400L + hours * 3_600L + minutes * 60L + seconds);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Cannot read PGInterval", ex);
            }
        }
        String text = String.valueOf(value);
        if (text.contains(":")) {
            String[] parts = text.split(":");
            if (parts.length >= 3) {
                long hours = Long.parseLong(parts[0].replaceAll("[^0-9-]", ""));
                long minutes = Long.parseLong(parts[1]);
                long seconds = Long.parseLong(parts[2].replaceAll("[^0-9].*", ""));
                return Duration.ofSeconds(hours * 3600 + minutes * 60 + seconds);
            }
        }
        throw new IllegalStateException("Unsupported departure time type: " + value.getClass());
    }

    /** Whole minutes from {@code from} to {@code to}: rounded up for the future, down for the past. */
    static long minutesBetween(LocalDateTime from, LocalDateTime to) {
        long diffSeconds = Duration.between(from, to).getSeconds();
        return diffSeconds >= 0
                ? (diffSeconds + 59) / 60
                : Math.floorDiv(diffSeconds, 60);
    }

    /** Keyset position in a stop's departure list: local departure date-time + trip id. */
    record DepartureCursor(LocalDateTime at, String tripId) {

        static final String NOW = "now";

        /**
         * Parses {@code "<localEpochSecond>:<tripId>"}; a missing value or {@code "now"} means just
         * before/after now.
         */
        static DepartureCursor parse(String value, LocalDateTime now) {
            if (value == null || value.isBlank() || NOW.equals(value)) {
                // Empty trip id sorts first, so "after now" includes departures at exactly now.
                return new DepartureCursor(now, "");
            }
            int separator = value.indexOf(':');
            if (separator <= 0 || separator == value.length() - 1) {
                throw invalid(value);
            }
            try {
                long seconds = Long.parseLong(value.substring(0, separator));
                if (seconds < 0) {
                    throw invalid(value);
                }
                return new DepartureCursor(
                        LocalDateTime.ofEpochSecond(seconds, 0, ZoneOffset.UTC),
                        value.substring(separator + 1)
                );
            } catch (NumberFormatException | DateTimeException ex) {
                throw invalid(value);
            }
        }

        String format() {
            return at.toEpochSecond(ZoneOffset.UTC) + ":" + tripId;
        }

        private static ResponseStatusException invalid(String value) {
            return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid departure cursor: " + value);
        }
    }

    private static String formatClock(Duration duration) {
        long total = duration.getSeconds();
        long hours = (total / 3600) % 24;
        long minutes = (total % 3600) / 60;
        return String.format("%02d:%02d", hours, minutes);
    }
}
