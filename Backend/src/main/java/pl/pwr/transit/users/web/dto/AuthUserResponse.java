package pl.pwr.transit.users.web.dto;

import pl.pwr.transit.tickets.service.MoneyUtils;
import pl.pwr.transit.users.entity.User;

public record AuthUserResponse(
        Long id,
        String email,
        String role,
        long balanceCents
) {
    public static AuthUserResponse from(User user) {
        return new AuthUserResponse(
                user.getId(),
                user.getEmail(),
                user.getRole().name(),
                MoneyUtils.toCents(user.getWalletBalance())
        );
    }
}
