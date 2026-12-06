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
import pl.pwr.transit.tickets.entity.TransactionType;
import pl.pwr.transit.tickets.entity.WalletTransaction;
import pl.pwr.transit.tickets.repository.PenaltyRepository;
import pl.pwr.transit.tickets.repository.PurchasedTicketRepository;
import pl.pwr.transit.tickets.repository.TicketTypeRepository;
import pl.pwr.transit.tickets.repository.WalletTransactionRepository;
import pl.pwr.transit.tickets.web.dto.PayPenaltyResponse;
import pl.pwr.transit.tickets.web.dto.PurchaseTicketResponse;
import pl.pwr.transit.tickets.web.dto.PurchasedTicketResponse;
import pl.pwr.transit.tickets.web.dto.TopUpResponse;
import pl.pwr.transit.transit.entity.Route;
import pl.pwr.transit.transit.repository.RouteRepository;
import pl.pwr.transit.transit.repository.StopRepository;
import pl.pwr.transit.users.entity.User;
import pl.pwr.transit.users.entity.UserRole;
import pl.pwr.transit.users.repository.FavoriteStopRepository;
import pl.pwr.transit.users.repository.SearchHistoryRepository;
import pl.pwr.transit.users.repository.UserRepository;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PassengerAccountServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private TicketTypeRepository ticketTypeRepository;
    @Mock
    private PurchasedTicketRepository purchasedTicketRepository;
    @Mock
    private WalletTransactionRepository walletTransactionRepository;
    @Mock
    private PenaltyRepository penaltyRepository;
    @Mock
    private FavoriteStopRepository favoriteStopRepository;
    @Mock
    private SearchHistoryRepository searchHistoryRepository;
    @Mock
    private RouteRepository routeRepository;
    @Mock
    private StopRepository stopRepository;

    private PassengerAccountService service;

    @BeforeEach
    void setUp() {
        service = new PassengerAccountService(
                userRepository,
                ticketTypeRepository,
                purchasedTicketRepository,
                walletTransactionRepository,
                penaltyRepository,
                favoriteStopRepository,
                searchHistoryRepository,
                routeRepository,
                stopRepository
        );
    }

    @Test
    void topUpIncreasesBalanceAndCreatesTransaction() {
        User user = passenger(1L, "10.00");
        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(walletTransactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> {
            WalletTransaction tx = inv.getArgument(0);
            tx.setId(50L);
            return tx;
        });

        TopUpResponse response = service.topUp(1L, 2000L);

        assertEquals(3000L, response.balanceCents());
        assertEquals(new BigDecimal("30.00"), user.getWalletBalance());
        assertEquals("TOP_UP", response.transaction().type());
        assertEquals(2000L, response.transaction().amountCents());
    }

    @Test
    void purchaseTicketDeductsBalanceAndSavesTicketAndTransaction() {
        User user = passenger(1L, "10.00");
        TicketType tariff = ticketType(2L, "30 minut", "5.60", 30, true);

        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(ticketTypeRepository.findById(2L)).thenReturn(Optional.of(tariff));
        when(purchasedTicketRepository.existsByCode(anyString())).thenReturn(false);
        when(purchasedTicketRepository.save(any(PurchasedTicket.class))).thenAnswer(inv -> {
            PurchasedTicket t = inv.getArgument(0);
            t.setId(99L);
            return t;
        });
        when(walletTransactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> {
            WalletTransaction tx = inv.getArgument(0);
            tx.setId(100L);
            return tx;
        });

        PurchaseTicketResponse response = service.purchaseTicket(1L, 2L);

        assertEquals(440L, response.balanceCents());
        assertEquals("99", response.ticket().id());
        assertTrue(response.ticket().code().startsWith("TR-"));
        assertEquals(560L, response.ticket().pricePaidCents());
        assertEquals(TransactionType.TICKET_PURCHASE.name(), response.transaction().type());
        assertEquals(-560L, response.transaction().amountCents());
        assertEquals("99", response.transaction().ticketId());
    }

    @Test
    void purchaseTicketFailsWhenBalanceInsufficient() {
        User user = passenger(1L, "2.00");
        TicketType tariff = ticketType(2L, "30 minut", "5.60", 30, true);

        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(ticketTypeRepository.findById(2L)).thenReturn(Optional.of(tariff));

        ApiException ex = assertThrows(ApiException.class, () -> service.purchaseTicket(1L, 2L));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertTrue(ex.getMessage().contains("brakuje"));
    }

    @Test
    void validateTicketSetsExpiryAndRouteAndRejectsSecondValidation() {
        User user = passenger(1L, "10.00");
        TicketType tariff = ticketType(3L, "60 minut", "6.80", 60, true);
        PurchasedTicket ticket = new PurchasedTicket();
        ticket.setId(7L);
        ticket.setUser(user);
        ticket.setTicketType(tariff);
        ticket.setCode("TR-ABCDEF");
        ticket.setPricePaid(new BigDecimal("6.80"));
        ticket.setPurchasedAt(Instant.now());

        Route route = new Route();
        route.setId("route-4");
        route.setShortName("4");

        when(purchasedTicketRepository.findByIdAndUserId(7L, 1L)).thenReturn(Optional.of(ticket));
        when(routeRepository.findById("route-4")).thenReturn(Optional.of(route));
        when(purchasedTicketRepository.save(any(PurchasedTicket.class))).thenAnswer(inv -> inv.getArgument(0));

        PurchasedTicketResponse validated = service.validateTicket(1L, 7L, "route-4");

        assertNotNull(validated.validatedAt());
        assertNotNull(validated.expiresAt());
        assertEquals(60L, Duration.between(validated.validatedAt(), validated.expiresAt()).toMinutes());
        assertEquals("route-4", validated.routeId());
        assertEquals("4", validated.routeShortName());

        ApiException second = assertThrows(ApiException.class,
                () -> service.validateTicket(1L, 7L, "route-4"));
        assertEquals(HttpStatus.CONFLICT, second.getStatus());
    }

    @Test
    void payPenaltyDeductsBalanceAndMarksPaid() {
        User user = passenger(1L, "250.00");
        Inspection inspection = new Inspection();
        inspection.setRouteShortName("8");
        inspection.setValid(false);

        Penalty penalty = new Penalty();
        penalty.setId(12L);
        penalty.setUser(user);
        penalty.setInspection(inspection);
        penalty.setPenaltyNumber("WR/2026/10483");
        penalty.setAmount(new BigDecimal("200.00"));
        penalty.setStatus(PenaltyStatus.UNPAID);
        penalty.setIssuedAt(Instant.now());
        penalty.setDueDate(Instant.now().plus(Duration.ofDays(14)));

        when(userRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(penaltyRepository.findByIdAndUserId(12L, 1L)).thenReturn(Optional.of(penalty));
        when(penaltyRepository.save(any(Penalty.class))).thenAnswer(inv -> inv.getArgument(0));
        when(walletTransactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> {
            WalletTransaction tx = inv.getArgument(0);
            tx.setId(300L);
            return tx;
        });

        PayPenaltyResponse response = service.payPenalty(1L, 12L);

        assertEquals(5000L, response.balanceCents());
        assertEquals("PAID", response.penalty().status());
        assertEquals(-20000L, response.transaction().amountCents());
        assertEquals("PENALTY_PAYMENT", response.transaction().type());
    }

    private static User passenger(Long id, String balance) {
        User user = new User();
        user.setId(id);
        user.setEmail("jan@pwr.edu.pl");
        user.setPasswordHash("hash");
        user.setRole(UserRole.PASSENGER);
        user.setWalletBalance(new BigDecimal(balance));
        return user;
    }

    private static TicketType ticketType(Long id, String name, String price, int minutes, boolean active) {
        TicketType type = new TicketType();
        type.setId(id);
        type.setName(name);
        type.setPrice(new BigDecimal(price));
        type.setValidityMinutes(minutes);
        type.setActive(active);
        return type;
    }
}
