package pl.pwr.transit.tickets.web.dto;

import jakarta.validation.constraints.NotBlank;

public record VerifyTicketRequest(
        @NotBlank(message = "Wpisz kod biletu.")
        String code,

        @NotBlank(message = "Wybierz linię kontroli.")
        String routeId
) {
}
