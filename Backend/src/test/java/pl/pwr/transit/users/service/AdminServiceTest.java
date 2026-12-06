package pl.pwr.transit.users.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import pl.pwr.transit.config.ApiException;
import pl.pwr.transit.tickets.entity.TicketType;
import pl.pwr.transit.tickets.repository.TicketTypeRepository;
import pl.pwr.transit.tickets.web.dto.SaveTicketTypeRequest;
import pl.pwr.transit.tickets.web.dto.TicketTypeResponse;
import pl.pwr.transit.users.entity.User;
import pl.pwr.transit.users.entity.UserRole;
import pl.pwr.transit.users.repository.UserRepository;
import pl.pwr.transit.users.web.dto.AdminUserResponse;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private TicketTypeRepository ticketTypeRepository;

    private AdminService service;

    @BeforeEach
    void setUp() {
        service = new AdminService(userRepository, ticketTypeRepository, new BCryptPasswordEncoder());
    }

    @Test
    void createInspectorAssignsInspectorRole() {
        when(userRepository.existsByEmailIgnoreCase("insp@transit.pwr.edu.pl")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(5L);
            return u;
        });

        AdminUserResponse created = service.createInspector("INSP@transit.pwr.edu.pl", "tajnehaslo1");

        assertEquals("5", created.id());
        assertEquals("insp@transit.pwr.edu.pl", created.email());
        assertEquals("INSPECTOR", created.role());
    }

    @Test
    void updateUserRolePromotesPassengerAndBlocksSelfDemotion() {
        User passenger = new User();
        passenger.setId(10L);
        passenger.setEmail("jan@pwr.edu.pl");
        passenger.setRole(UserRole.PASSENGER);
        passenger.setWalletBalance(BigDecimal.ZERO);

        when(userRepository.findById(10L)).thenReturn(Optional.of(passenger));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminUserResponse promoted = service.updateUserRole(1L, 10L, UserRole.INSPECTOR);
        assertEquals("INSPECTOR", promoted.role());

        ApiException selfEdit = assertThrows(ApiException.class,
                () -> service.updateUserRole(1L, 1L, UserRole.PASSENGER));
        assertEquals(HttpStatus.BAD_REQUEST, selfEdit.getStatus());
    }

    @Test
    void createAndUpdateTicketTypeSavesPrices() {
        when(ticketTypeRepository.save(any(TicketType.class))).thenAnswer(inv -> {
            TicketType t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(6L);
            }
            return t;
        });

        TicketTypeResponse created = service.createTicketType(
                new SaveTicketTypeRequest("45 minut", 620L, 45, true)
        );
        assertEquals("6", created.id());
        assertEquals(620L, created.priceCents());
        assertEquals(45, created.validityMinutes());

        TicketType existing = new TicketType();
        existing.setId(6L);
        existing.setName("45 minut");
        existing.setPrice(new BigDecimal("6.20"));
        existing.setValidityMinutes(45);
        existing.setActive(true);
        when(ticketTypeRepository.findById(6L)).thenReturn(Optional.of(existing));

        TicketTypeResponse updated = service.updateTicketType(
                6L,
                new SaveTicketTypeRequest("45 minut (nowa cena)", 700L, 45, false)
        );
        assertEquals(700L, updated.priceCents());
        assertEquals(false, updated.active());
    }
}
