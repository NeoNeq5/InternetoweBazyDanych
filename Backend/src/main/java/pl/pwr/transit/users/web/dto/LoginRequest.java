package pl.pwr.transit.users.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "Podaj adres e-mail.")
        @Email(message = "Podaj poprawny adres e-mail.")
        String email,

        @NotBlank(message = "Podaj hasło.")
        String password
) {
}
