package pl.pwr.transit.users.security;

import pl.pwr.transit.users.entity.UserRole;

public record AuthenticatedUser(
        Long id,
        String email,
        UserRole role
) {
}
