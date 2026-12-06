package pl.pwr.transit.tickets.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import pl.pwr.transit.config.ApiException;
import pl.pwr.transit.tickets.entity.Inspection;
import pl.pwr.transit.tickets.entity.Penalty;
import pl.pwr.transit.tickets.entity.PenaltyStatus;
import pl.pwr.transit.tickets.entity.PurchasedTicket;
import pl.pwr.transit.tickets.entity.TicketType;
import pl.pwr.transit.tickets.repository.InspectionRepository;
import pl.pwr.transit.tickets.repository.PenaltyRepository;
import pl.pwr.transit.tickets.repository.PurchasedTicketRepository;
import pl.pwr.transit.tickets.web.dto.InspectionResponse;
import pl.pwr.transit.tickets.web.dto.InspectorPenaltyResponse;
import pl.pwr.transit.tickets.web.dto.IssuePenaltyRequest;
import pl.pwr.transit.transit.entity.Route;
import pl.pwr.transit.transit.repository.RouteRepository;
import pl.pwr.transit.users.entity.User;
import pl.pwr.transit.users.entity.UserRole;
import pl.pwr.transit.users.repository.UserRepository;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspectorServiceTest {

    @Mock
    private InspectionRepository inspectionRepository;
    @Mock
    private PenaltyRepository penaltyRepository;
    @Mock
    private PurchasedTicketRepository purchasedTicketRepository;
    @Mock
    private RouteRepository routeRepository;
    @Mock
    private UserRepository userRepository;

    private InspectorService service;

    @BeforeEach
    void setUp() {
        service = new InspectorService(
                inspectionRepository,
                penaltyRepository,
                purchasedTicketRepository,
                routeRepository,
                userRepository
        );
    }

    @Test
    void verifyTicketReturnsValidForActiveValidatedTicket() {
        Route route = route("route-4", "4");
        User inspector = user(2L, "insp@transit.pwr.edu.pl", UserRole.INSPECTOR);
        User passenger = user(3L, "jan@pwr.edu.pl", UserRole.PASSENGER);

        TicketType type = new TicketType();
        type.setId(1L);
        type.setName("60 minut");

        PurchasedTicket ticket = new PurchasedTicket();
        ticket.setId(10L);
        ticket.setCode("TR-112233");
        ticket.setUser(passenger);
        ticket.setTicketType(type);
        ticket.setValidatedAt(Instant.now().minus(Duration.ofMinutes(10)));
        ticket.setExpiresAt(Instant.now().plus(Duration.ofMinutes(50)));

        when(routeRepository.findById("route-4")).thenReturn(Optional.of(route));
        when(purchasedTicketRepository.findByCodeIgnoreCase("TR-112233")).thenReturn(Optional.of(ticket));
        when(userRepository.getReferenceById(2L)).thenReturn(inspector);
        when(inspectionRepository.save(any(Inspection.class))).thenAnswer(inv -> {
            Inspection i = inv.getArgument(0);
            i.setId(44L);
            return i;
        });

        InspectionResponse response = service.verifyTicket(2L, "TR-112233", "route-4");

        assertTrue(response.valid());
        assertEquals("44", response.id());
        assertEquals("TR-112233", response.ticketCode());
        assertEquals("jan@pwr.edu.pl", response.passengerEmail());
    }

    @Test
    void verifyTicketReturnsInvalidWhenNotFound() {
        Route route = route("route-4", "4");
        when(routeRepository.findById("route-4")).thenReturn(Optional.of(route));
        when(purchasedTicketRepository.findByCodeIgnoreCase("TR-MISSING")).thenReturn(Optional.empty());
        when(userRepository.getReferenceById(2L)).thenReturn(user(2L, "insp@transit.pwr.edu.pl", UserRole.INSPECTOR));
        when(inspectionRepository.save(any(Inspection.class))).thenAnswer(inv -> {
            Inspection i = inv.getArgument(0);
            i.setId(45L);
            return i;
        });

        InspectionResponse response = service.verifyTicket(2L, "TR-MISSING", "route-4");

        assertFalse(response.valid());
        assertTrue(response.reason().contains("Nie znaleziono"));
    }

    @Test
    void issuePenaltyCreatesInspectionAndPenaltyForPassengerWithoutTicket() {
        Route route = route("route-8", "8");
        User inspector = user(2L, "insp@transit.pwr.edu.pl", UserRole.INSPECTOR);
        User passenger = user(3L, "jan@pwr.edu.pl", UserRole.PASSENGER);

        when(routeRepository.findById("route-8")).thenReturn(Optional.of(route));
        when(userRepository.getReferenceById(2L)).thenReturn(inspector);
        when(inspectionRepository.save(any(Inspection.class))).thenAnswer(inv -> {
            Inspection i = inv.getArgument(0);
            i.setId(77L);
            return i;
        });
        when(userRepository.findByEmailIgnoreCase("jan@pwr.edu.pl")).thenReturn(Optional.of(passenger));
        when(penaltyRepository.existsByPenaltyNumber(anyString())).thenReturn(false);
        when(penaltyRepository.save(any(Penalty.class))).thenAnswer(inv -> {
            Penalty p = inv.getArgument(0);
            p.setId(88L);
            return p;
        });

        InspectorPenaltyResponse response = service.issuePenalty(
                2L,
                new IssuePenaltyRequest(null, "route-8", "jan@pwr.edu.pl", null, null, 20000L, 14)
        );

        assertEquals("88", response.id());
        assertEquals("77", response.inspectionId());
        assertEquals("jan@pwr.edu.pl", response.passengerEmail());
        assertEquals(20000L, response.amountCents());
        assertEquals(PenaltyStatus.UNPAID.name(), response.status());
        assertTrue(response.penaltyNumber().startsWith("WR/"));
    }

    @Test
    void issuePenaltyRejectsValidInspection() {
        Inspection validInspection = new Inspection();
        validInspection.setId(10L);
        validInspection.setValid(true);

        when(inspectionRepository.findByIdAndInspectorId(10L, 2L)).thenReturn(Optional.of(validInspection));

        ApiException ex = assertThrows(ApiException.class, () -> service.issuePenalty(
                2L,
                new IssuePenaltyRequest(10L, null, "jan@pwr.edu.pl", null, null, 20000L, 14)
        ));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    private static Route route(String id, String shortName) {
        Route r = new Route();
        r.setId(id);
        r.setShortName(shortName);
        return r;
    }

    private static User user(Long id, String email, UserRole role) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setRole(role);
        u.setWalletBalance(BigDecimal.ZERO);
        return u;
    }
}
