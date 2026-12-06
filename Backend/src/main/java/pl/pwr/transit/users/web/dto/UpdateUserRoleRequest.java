package pl.pwr.transit.users.web.dto;

import jakarta.validation.constraints.NotNull;
import pl.pwr.transit.users.entity.UserRole;

public record UpdateUserRoleRequest(
        @NotNull(message = "Wybierz rolę użytkownika.")
        UserRole role
) {
}
