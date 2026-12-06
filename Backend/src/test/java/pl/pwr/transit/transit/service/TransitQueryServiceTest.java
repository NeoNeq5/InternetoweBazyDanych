package pl.pwr.transit.transit.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import pl.pwr.transit.transit.entity.Route;
import pl.pwr.transit.transit.entity.RouteShape;
import pl.pwr.transit.transit.entity.RouteStop;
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
import pl.pwr.transit.transit.web.dto.StopRouteResponse;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransitQueryServiceTest {

    @Mock
    private StopRepository stopRepository;
    @Mock
    private RouteRepository routeRepository;
    @Mock
    private RouteShapeRepository routeShapeRepository;
    @Mock
    private RouteStopRepository routeStopRepository;
    @Mock
    private ServiceDateRepository serviceDateRepository;
    @Mock
    private StopTimeRepository stopTimeRepository;
    @Mock
    private TripRepository tripRepository;

    private TransitQueryService service() {
        return new TransitQueryService(
                stopRepository,
                routeRepository,
                routeShapeRepository,
                routeStopRepository,
                serviceDateRepository,
                stopTimeRepository,
                tripRepository,
                JsonMapper.builder().build()
        );
    }

    @Test
    void readsShapePointsUsingJacksonObjectMapper() {
        TransitQueryService service = service();

        RouteShape shape = new RouteShape();
        shape.setRouteId("4");
        shape.setDirectionId((short) 0);
        shape.setPointsJson("[[51.100000,17.010000],[51.110000,17.020000]]");

        when(routeRepository.existsById("4")).thenReturn(true);
        when(routeShapeRepository.findByRouteIdOrderByDirectionIdAsc("4")).thenReturn(List.of(shape));
        when(tripRepository.findMainHeadsigns("4")).thenReturn(List.<Object[]>of(new Object[]{"4", (short) 0, "BISKUPIN"}));

        List<RouteShapeResponse> responses = service.routeShapes("4");

        assertEquals(1, responses.size());
        assertEquals((short) 0, responses.getFirst().directionId());
        assertEquals("BISKUPIN", responses.getFirst().headsign());
        assertEquals(List.of(List.of(51.1, 17.01), List.of(51.11, 17.02)), responses.getFirst().points());
    }

    @Test
    void pagesBackwardAcrossDaysAndReturnsAscendingOrder() {
        LocalDate today = LocalDate.now(ZoneId.of("Europe/Warsaw"));
        LocalDate yesterday = today.minusDays(1);
        when(stopRepository.findGroupMemberIds("100")).thenReturn(List.of("100", "200"));
        when(serviceDateRepository.findServiceIdsByDate(today)).thenReturn(List.of("svc"));
        LocalDateTime cursorAt = today.atTime(0, 10);
        String cursor = cursorAt.toEpochSecond(ZoneOffset.UTC) + ":3_200";
        // Repository returns the closest-first (descending) page.
        when(stopTimeRepository.findDeparturesBefore(
                eq(List.of("100", "200")), eq(""), eq((short) -1),
                eq(today.minusDays(7)), eq(today.plusDays(7)),
                eq(today + " 00:10:00"), eq("3_200"), eq(15)
        )).thenReturn(List.of(
                // Night trip of yesterday's service day, after midnight.
                row(yesterday, Duration.ofHours(24).plusMinutes(5), "3_190", "7"),
                row(yesterday, Duration.ofHours(23).plusMinutes(40), "3_180", "1")
        ));

        List<DepartureResponse> page = service().departures("100", null, null, 15, cursor, null);

        assertEquals(List.of("3_180", "3_190"), page.stream().map(DepartureResponse::tripId).toList());
        assertEquals("23:40", page.getFirst().departureTime());
        assertEquals("00:05", page.getLast().departureTime());
        assertEquals(yesterday, page.getLast().serviceDate());
        assertEquals(today.atTime(0, 5), page.getLast().departureAt());
        assertEquals(
                today.atTime(0, 5).toEpochSecond(ZoneOffset.UTC) + ":3_190",
                page.getLast().cursor()
        );
    }

    @Test
    void shiftsFallbackTimetableOntoTodayWhenFeedDoesNotCoverToday() {
        LocalDate today = LocalDate.now(ZoneId.of("Europe/Warsaw"));
        LocalDate lastWeek = today.minusDays(7);
        when(stopRepository.findGroupMemberIds("100")).thenReturn(List.of("100", "200"));
        when(routeRepository.existsById("7")).thenReturn(true);
        when(serviceDateRepository.findServiceIdsByDate(today)).thenReturn(List.of());
        when(serviceDateRepository.findDistinctServiceDates()).thenReturn(List.of(lastWeek));
        when(stopTimeRepository.findDeparturesAfter(
                eq(List.of("100", "200")), eq("7"), eq((short) 1),
                eq(lastWeek.minusDays(7)), eq(lastWeek.plusDays(7)),
                anyString(), eq(""), eq(12)
        )).thenReturn(List.<Object[]>of(row(lastWeek, Duration.ofHours(23).plusMinutes(59), "3_1", "7")));

        List<DepartureResponse> page = service().departures("100", "7", (short) 1, 12, null, null);

        assertEquals(1, page.size());
        assertEquals(today, page.getFirst().serviceDate());
        assertEquals(today.atTime(23, 59), page.getFirst().departureAt());
    }

    @Test
    void mergesRoutesOfPolesAtTheSameCoordinates() {
        when(stopRepository.findGroupMemberIds("100")).thenReturn(List.of("100", "200"));
        when(routeStopRepository.findByStopIdInOrderByRouteIdAscDirectionIdAsc(List.of("100", "200")))
                .thenReturn(List.of(
                        link("7", "100", (short) 0, "KLECINA"),
                        link("7", "200", (short) 0, "KLECINA"),
                        link("7", "100", (short) 1, "POŚWIĘTNE"),
                        link("132", "200", (short) 0, "KROMERA")
                ));
        when(routeRepository.findById("7")).thenReturn(Optional.of(route("7", VehicleType.TRAM)));
        when(routeRepository.findById("132")).thenReturn(Optional.of(route("132", VehicleType.BUS)));

        List<StopRouteResponse> routes = service().routesForStop("100");

        assertEquals(List.of("132", "7"), routes.stream().map(StopRouteResponse::id).toList());
        assertEquals(
                List.of((short) 0, (short) 1),
                routes.getLast().directions().stream().map(StopRouteResponse.DirectionOption::directionId).toList()
        );
    }

    @Test
    void unknownStopIsNotFound() {
        when(stopRepository.findGroupMemberIds("nope")).thenReturn(List.of());

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service().departures("nope", null, null, 10, null, null)
        );
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    @Test
    void rejectsBeforeAndAfterTogether() {
        when(stopRepository.findGroupMemberIds("100")).thenReturn(List.of("100", "200"));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service().departures("100", null, null, 10, "now", "60:x")
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void parsesDepartureCursors() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 21, 0);
        LocalDateTime at = LocalDateTime.of(2026, 12, 7, 1, 5);
        long epoch = at.toEpochSecond(ZoneOffset.UTC);
        assertEquals(new TransitQueryService.DepartureCursor(now, ""), TransitQueryService.DepartureCursor.parse("now", now));
        assertEquals(new TransitQueryService.DepartureCursor(now, ""), TransitQueryService.DepartureCursor.parse(null, now));
        TransitQueryService.DepartureCursor parsed =
                TransitQueryService.DepartureCursor.parse(epoch + ":3_17754490", now);
        assertEquals(new TransitQueryService.DepartureCursor(at, "3_17754490"), parsed);
        assertEquals(epoch + ":3_17754490", parsed.format());
        assertThrows(ResponseStatusException.class, () -> TransitQueryService.DepartureCursor.parse("abc:1", now));
        assertThrows(ResponseStatusException.class, () -> TransitQueryService.DepartureCursor.parse("60:", now));
        assertThrows(ResponseStatusException.class, () -> TransitQueryService.DepartureCursor.parse("-5:x", now));
    }

    @Test
    void roundsMinutesUpForFutureAndDownForPast() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 23, 50);
        assertEquals(0, TransitQueryService.minutesBetween(now, now));
        assertEquals(1, TransitQueryService.minutesBetween(now, now.plusSeconds(30)));
        assertEquals(-1, TransitQueryService.minutesBetween(now, now.minusSeconds(30)));
        assertEquals(-2, TransitQueryService.minutesBetween(now, now.minusSeconds(100)));
        assertEquals(24 * 60 + 15, TransitQueryService.minutesBetween(now, now.plusDays(1).plusMinutes(15)));
    }

    private static RouteStop link(String routeId, String stopId, short directionId, String headsign) {
        RouteStop link = new RouteStop();
        link.setRouteId(routeId);
        link.setStopId(stopId);
        link.setDirectionId(directionId);
        link.setHeadsign(headsign);
        return link;
    }

    private static Route route(String id, VehicleType vehicleType) {
        Route route = new Route();
        route.setId(id);
        route.setShortName(id);
        route.setLongName(id);
        route.setVehicleType(vehicleType);
        route.setActive(true);
        return route;
    }

    private static Object[] row(LocalDate serviceDate, Duration departure, String tripId, String routeId) {
        return new Object[]{serviceDate, departure, "KLECINA", tripId, routeId, routeId, "tram", (short) 0};
    }
}
