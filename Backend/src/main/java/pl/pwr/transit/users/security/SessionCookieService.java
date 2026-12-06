package pl.pwr.transit.users.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.pwr.transit.users.entity.User;
import pl.pwr.transit.users.entity.UserSession;
import pl.pwr.transit.users.repository.UserSessionRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class SessionCookieService {

    public static final String COOKIE_NAME = "TRANSIT_SESSION";
    private static final Duration SESSION_TTL = Duration.ofDays(7);

    private final UserSessionRepository sessionRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final boolean cookieSecure;

    public SessionCookieService(
            UserSessionRepository sessionRepository,
            @Value("${transit.auth.cookie-secure:false}") boolean cookieSecure
    ) {
        this.sessionRepository = sessionRepository;
        this.cookieSecure = cookieSecure;
    }

    @Transactional
    public ResponseCookie createSessionCookie(User user) {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Instant now = Instant.now();
        UserSession session = new UserSession();
        session.setTokenHash(hashToken(rawToken));
        session.setUser(user);
        session.setCreatedAt(now);
        session.setExpiresAt(now.plus(SESSION_TTL));
        sessionRepository.save(session);

        return ResponseCookie.from(COOKIE_NAME, rawToken)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path("/")
                .maxAge(SESSION_TTL)
                .build();
    }

    @Transactional(readOnly = true)
    public Optional<AuthenticatedUser> resolveUser(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        return sessionRepository.findActiveWithUserByTokenHash(hashToken(rawToken), Instant.now())
                .map(session -> new AuthenticatedUser(
                        session.getUser().getId(),
                        session.getUser().getEmail(),
                        session.getUser().getRole()
                ));
    }

    @Transactional
    public ResponseCookie invalidateSessionCookie(String rawToken) {
        if (rawToken != null && !rawToken.isBlank()) {
            sessionRepository.deleteById(hashToken(rawToken));
        }
        return ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ZERO)
                .build();
    }

    public Optional<String> extractRawToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return Optional.of(cookie.getValue());
            }
        }
        return Optional.empty();
    }

    private static String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
