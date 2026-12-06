package pl.pwr.transit.users.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.users.entity.UserSession;

import java.time.Instant;
import java.util.Optional;

public interface UserSessionRepository extends JpaRepository<UserSession, String> {

    @Query("""
            select s from UserSession s
            join fetch s.user
            where s.tokenHash = :tokenHash
              and s.expiresAt > :now
            """)
    Optional<UserSession> findActiveWithUserByTokenHash(
            @Param("tokenHash") String tokenHash,
            @Param("now") Instant now
    );

    void deleteByExpiresAtBefore(Instant now);
}
