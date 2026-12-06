package pl.pwr.transit.users.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateInspectorRequest(
        @NotBlank(message = "Podaj adres e-mail kontrolera.")
        @Email(message = "Podaj poprawny adres e-mail.")
        String email,

        @NotBlank(message = "Podaj hasło początkowe.")
        @Size(min = 8, max = 128, message = "Hasło musi mieć co najmniej 8 znaków.")
        String password
) {
}
