package pl.pwr.transit.tickets.web.dto;

import jakarta.validation.constraints.NotNull;

public record PurchaseTicketRequest(
        @NotNull(message = "Wybierz rodzaj biletu.")
        Long ticketTypeId
) {
}
