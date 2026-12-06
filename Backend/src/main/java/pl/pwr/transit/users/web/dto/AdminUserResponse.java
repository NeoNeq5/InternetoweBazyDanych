package pl.pwr.transit.users.web.dto;

import pl.pwr.transit.tickets.service.MoneyUtils;
import pl.pwr.transit.users.entity.User;

public record AdminUserResponse(
        String id,
        String email,
        String role,
        long balanceCents
) {
    public static AdminUserResponse from(User user) {
        return new AdminUserResponse(
                String.valueOf(user.getId()),
                user.getEmail(),
                user.getRole().name(),
                MoneyUtils.toCents(user.getWalletBalance())
        );
    }
}
