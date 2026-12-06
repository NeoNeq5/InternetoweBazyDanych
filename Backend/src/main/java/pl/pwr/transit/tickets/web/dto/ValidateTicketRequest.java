package pl.pwr.transit.tickets.web.dto;

import jakarta.validation.constraints.NotBlank;

public record ValidateTicketRequest(
        @NotBlank(message = "Wybierz linię, na której kasujesz bilet.")
        String routeId
) {
}
