package pl.pwr.transit.users.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import pl.pwr.transit.config.ApiException;
import pl.pwr.transit.users.entity.User;
import pl.pwr.transit.users.entity.UserRole;
import pl.pwr.transit.users.entity.UserSession;
import pl.pwr.transit.users.repository.UserRepository;
import pl.pwr.transit.users.repository.UserSessionRepository;
import pl.pwr.transit.users.security.AuthenticatedUser;
import pl.pwr.transit.users.security.SessionCookieService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthAndSessionTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserSessionRepository userSessionRepository;

    private PasswordEncoder passwordEncoder;
    private AuthService authService;
    private SessionCookieService sessionCookieService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        authService = new AuthService(userRepository, passwordEncoder);
        sessionCookieService = new SessionCookieService(userSessionRepository, false);
    }

    @Test
    void registerNormalizesEmailHashesPasswordAndAssignsPassengerRole() {
        when(userRepository.existsByEmailIgnoreCase("jan.nowak@pwr.edu.pl")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(10L);
            return u;
        });

        User created = authService.register("  Jan.Nowak@pwr.edu.pl ", "tajnehaslo1");

        assertEquals(10L, created.getId());
        assertEquals("jan.nowak@pwr.edu.pl", created.getEmail());
        assertEquals(UserRole.PASSENGER, created.getRole());
        assertEquals(new BigDecimal("0.00"), created.getWalletBalance());
        assertNotEquals("tajnehaslo1", created.getPasswordHash());
        assertTrue(passwordEncoder.matches("tajnehaslo1", created.getPasswordHash()));
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(userRepository.existsByEmailIgnoreCase("jan@pwr.edu.pl")).thenReturn(true);

        ApiException ex = assertThrows(ApiException.class,
                () -> authService.register("jan@pwr.edu.pl", "tajnehaslo1"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    void authenticateSucceedsWithValidPasswordAndFailsWithWrongPassword() {
        User user = new User();
        user.setId(1L);
        user.setEmail("jan@pwr.edu.pl");
        user.setPasswordHash(passwordEncoder.encode("tajnehaslo1"));
        user.setRole(UserRole.PASSENGER);
        user.setWalletBalance(BigDecimal.ZERO);

        when(userRepository.findByEmailIgnoreCase("jan@pwr.edu.pl")).thenReturn(Optional.of(user));

        User authed = authService.authenticate("JAN@pwr.edu.pl", "tajnehaslo1");
        assertEquals(1L, authed.getId());

        ApiException ex = assertThrows(ApiException.class,
                () -> authService.authenticate("jan@pwr.edu.pl", "zlehaslo"));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    void sessionCookieCreatesHttpOnlyCookieAndResolvesAndInvalidatesSession() {
        User user = new User();
        user.setId(7L);
        user.setEmail("anna@pwr.edu.pl");
        user.setRole(UserRole.PASSENGER);

        ResponseCookie cookie = sessionCookieService.createSessionCookie(user);
        assertEquals(SessionCookieService.COOKIE_NAME, cookie.getName());
        assertTrue(cookie.isHttpOnly());
        assertEquals("Lax", cookie.getSameSite());
        assertEquals("/", cookie.getPath());
        assertTrue(cookie.getMaxAge().toDays() >= 7);

        ArgumentCaptor<UserSession> captor = ArgumentCaptor.forClass(UserSession.class);
        verify(userSessionRepository).save(captor.capture());
        UserSession saved = captor.getValue();
        assertNotEquals(cookie.getValue(), saved.getTokenHash());
        assertTrue(saved.getExpiresAt().isAfter(Instant.now()));

        when(userSessionRepository.findActiveWithUserByTokenHash(eq(saved.getTokenHash()), any(Instant.class)))
                .thenReturn(Optional.of(saved));

        Optional<AuthenticatedUser> resolved = sessionCookieService.resolveUser(cookie.getValue());
        assertTrue(resolved.isPresent());
        assertEquals(7L, resolved.get().id());
        assertEquals("anna@pwr.edu.pl", resolved.get().email());

        ResponseCookie cleared = sessionCookieService.invalidateSessionCookie(cookie.getValue());
        assertEquals(0, cleared.getMaxAge().getSeconds());
        verify(userSessionRepository).deleteById(saved.getTokenHash());
    }
}
