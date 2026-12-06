package pl.pwr.transit.tickets.web.dto;

import pl.pwr.transit.tickets.entity.PurchasedTicket;
import pl.pwr.transit.tickets.service.MoneyUtils;

import java.time.Instant;

public record PurchasedTicketResponse(
        String id,
        String ticketTypeId,
        String code,
        long pricePaidCents,
        Instant purchasedAt,
        Instant validatedAt,
        Instant expiresAt,
        String routeId,
        String routeShortName
) {
    public static PurchasedTicketResponse from(PurchasedTicket ticket) {
        return new PurchasedTicketResponse(
                String.valueOf(ticket.getId()),
                String.valueOf(ticket.getTicketType().getId()),
                ticket.getCode(),
                MoneyUtils.toCents(ticket.getPricePaid()),
                ticket.getPurchasedAt(),
                ticket.getValidatedAt(),
                ticket.getExpiresAt(),
                ticket.getValidatedRoute() != null ? ticket.getValidatedRoute().getId() : null,
                ticket.getValidatedRouteShortName()
        );
    }
}
