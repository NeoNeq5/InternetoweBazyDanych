package pl.pwr.transit.transit.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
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
import pl.pwr.transit.transit.web.dto.ActiveVehicleResponse;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VehiclePositionServiceTest {

    @Mock
    private HttpMpkVehicleClient vehicleClient;
    @Mock
    private RouteRepository routeRepository;
    @Mock
    private StopRepository stopRepository;
    @Mock
    private RouteStopRepository routeStopRepository;
    @Mock
    private ActiveVehicleRepository activeVehicleRepository;
    @Mock
    private VehiclePositionRepository vehiclePositionRepository;
    @Mock
    private VehicleDirectionResolver directionResolver;

    private VehiclePositionService service;

    @BeforeEach
    void setUp() {
        TransactionTemplate txTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(mock(TransactionStatus.class));
            }
        };
        VehiclePositionProperties props = new VehiclePositionProperties(
                "https://mpk.wroc.pl/bus_position",
                true,
                15000,
                3000,
                120,
                60,
                "test"
        );
        service = new VehiclePositionService(
                vehicleClient,
                props,
                routeRepository,
                stopRepository,
                routeStopRepository,
                activeVehicleRepository,
                vehiclePositionRepository,
                txTemplate,
                directionResolver
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void refreshMatchesCaseInsensitiveRouteAndSkipsHistoryWhenStationary() {
        Route routeA = new Route();
        routeA.setId("A");
        routeA.setShortName("A");
        routeA.setVehicleType(VehicleType.BUS);

        ActiveVehicle existing = new ActiveVehicle();
        existing.setMpkCourseId(101L);
        existing.setLine("A");
        existing.setVehicleType(VehicleType.BUS);
        existing.setLat(51.100000);
        existing.setLon(17.030000);
        existing.setUpdatedAt(Instant.now().minusSeconds(15));

        when(routeRepository.findByActiveTrueOrderByShortNameAsc()).thenReturn(List.of(routeA));
        when(routeRepository.getReferenceById("A")).thenReturn(routeA);
        when(activeVehicleRepository.findAll()).thenReturn(List.of(existing));
        when(vehicleClient.fetchPositions(List.of(routeA))).thenReturn(List.of(
                new MpkVehiclePosition(101L, "a", VehicleType.BUS, 51.100000, 17.030000),
                new MpkVehiclePosition(202L, "a", VehicleType.BUS, 51.110000, 17.040000)
        ));

        int updated = service.refreshPositions();

        assertEquals(2, updated);

        ArgumentCaptor<List<ActiveVehicle>> activeCaptor = ArgumentCaptor.forClass(List.class);
        verify(activeVehicleRepository).saveAll(activeCaptor.capture());
        assertEquals(2, activeCaptor.getValue().size());
        assertEquals("A", activeCaptor.getValue().get(0).getLine());
        assertEquals("A", activeCaptor.getValue().get(1).getRoute().getId());

        ArgumentCaptor<List<VehiclePosition>> historyCaptor = ArgumentCaptor.forClass(List.class);
        verify(vehiclePositionRepository).saveAll(historyCaptor.capture());
        assertEquals(1, historyCaptor.getValue().size());
        assertEquals(202L, historyCaptor.getValue().getFirst().getMpkCourseId());

        verify(activeVehicleRepository).deleteOlderThan(any(Instant.class));
        verify(vehiclePositionRepository).deleteOlderThan(any(Instant.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void refreshResolvesDirectionFromHistoryAndKeepsItWhileStanding() {
        Route route1 = new Route();
        route1.setId("1");
        route1.setShortName("1");
        route1.setVehicleType(VehicleType.TRAM);

        // Moving tram: newest past point is too close (jitter), the older one is far enough.
        VehiclePosition jitter = position(301L, 51.120005, 17.040005);
        VehiclePosition earlier = position(301L, 51.119000, 17.038000);

        // Tram standing at a stop for a while: no usable history, direction known from before.
        ActiveVehicle standing = new ActiveVehicle();
        standing.setMpkCourseId(302L);
        standing.setLine("1");
        standing.setVehicleType(VehicleType.TRAM);
        standing.setRoute(route1);
        standing.setLat(51.130000);
        standing.setLon(17.050000);
        standing.setDirectionId((short) 1);
        standing.setHeadsign("POŚWIĘTNE");
        standing.setUpdatedAt(Instant.now().minusSeconds(15));

        when(routeRepository.findByActiveTrueOrderByShortNameAsc()).thenReturn(List.of(route1));
        when(routeRepository.getReferenceById("1")).thenReturn(route1);
        when(activeVehicleRepository.findAll()).thenReturn(List.of(standing));
        when(vehiclePositionRepository.findByFetchedAtGreaterThanEqualOrderByMpkCourseIdAscFetchedAtDesc(any(Instant.class)))
                .thenReturn(List.of(jitter, earlier));
        when(vehicleClient.fetchPositions(List.of(route1))).thenReturn(List.of(
                new MpkVehiclePosition(301L, "1", VehicleType.TRAM, 51.120000, 17.040000),
                new MpkVehiclePosition(302L, "1", VehicleType.TRAM, 51.130000, 17.050000)
        ));
        when(directionResolver.resolveDirection(
                "1",
                new RouteDirectionMatcher.Point(51.119000, 17.038000),
                new RouteDirectionMatcher.Point(51.120000, 17.040000)
        )).thenReturn(Optional.of((short) 0));
        when(directionResolver.headsign("1", (short) 0)).thenReturn("BISKUPIN");
        when(directionResolver.headsign("1", (short) 1)).thenReturn("POŚWIĘTNE");

        service.refreshPositions();

        ArgumentCaptor<List<ActiveVehicle>> activeCaptor = ArgumentCaptor.forClass(List.class);
        verify(activeVehicleRepository).saveAll(activeCaptor.capture());
        ActiveVehicle moving = activeCaptor.getValue().get(0);
        assertEquals(301L, moving.getMpkCourseId());
        assertEquals((short) 0, moving.getDirectionId());
        assertEquals("BISKUPIN", moving.getHeadsign());
        ActiveVehicle stillStanding = activeCaptor.getValue().get(1);
        assertEquals((short) 1, stillStanding.getDirectionId());
        assertEquals("POŚWIĘTNE", stillStanding.getHeadsign());
    }

    private static VehiclePosition position(long courseId, double lat, double lon) {
        VehiclePosition position = new VehiclePosition();
        position.setMpkCourseId(courseId);
        position.setLat(lat);
        position.setLon(lon);
        return position;
    }

    @Test
    void findVehiclesByStopFiltersByServingRoutes() {
        Route route4 = new Route();
        route4.setId("4");
        route4.setShortName("4");
        route4.setVehicleType(VehicleType.TRAM);

        RouteStop rs = new RouteStop();
        rs.setRouteId("4");
        rs.setStopId("stop-1");
        rs.setDirectionId((short) 0);

        ActiveVehicle vehicle = new ActiveVehicle();
        vehicle.setMpkCourseId(9001L);
        vehicle.setLine("4");
        vehicle.setVehicleType(VehicleType.TRAM);
        vehicle.setRoute(route4);
        vehicle.setLat(51.108);
        vehicle.setLon(17.038);
        vehicle.setUpdatedAt(Instant.parse("2026-12-06T19:00:00Z"));

        when(stopRepository.findGroupMemberIds("stop-1")).thenReturn(List.of("stop-1", "stop-1-bus"));
        when(routeStopRepository.findByStopIdInOrderByRouteIdAscDirectionIdAsc(List.of("stop-1", "stop-1-bus")))
                .thenReturn(List.of(rs));
        when(activeVehicleRepository.findByRouteIdInOrderByLineAscMpkCourseIdAsc(Set.of("4")))
                .thenReturn(List.of(vehicle));

        List<ActiveVehicleResponse> result = service.findVehicles(null, "stop-1");

        assertEquals(1, result.size());
        assertEquals(9001L, result.getFirst().courseId());
        assertEquals("4", result.getFirst().routeId());
        verify(activeVehicleRepository, never()).findAllByOrderByLineAscMpkCourseIdAsc();
    }

    @Test
    void findVehiclesThrowsNotFoundForMissingRoute() {
        when(routeRepository.existsById("missing")).thenReturn(false);
        assertThrows(ResponseStatusException.class, () -> service.findVehicles("missing", null));
    }
}
