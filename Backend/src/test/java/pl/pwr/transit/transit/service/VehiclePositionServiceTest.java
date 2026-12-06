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
import pl.pwr.transit.transit.web.dto.ActiveVehicleResponse;

import java.time.Instant;
import java.util.List;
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
                txTemplate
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
