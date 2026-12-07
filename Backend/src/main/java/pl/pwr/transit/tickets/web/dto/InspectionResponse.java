package pl.pwr.transit.tickets.web.dto;

import pl.pwr.transit.tickets.entity.Inspection;
import pl.pwr.transit.tickets.entity.PurchasedTicket;

import java.time.Instant;

public record InspectionResponse(
        String id,
        boolean valid,
        String reason,
        String routeId,
        String routeShortName,
        Instant inspectedAt,
        String ticketCode,
        String ticketTypeName,
        String ticketRouteShortName,
        String passengerEmail,
        Instant validatedAt,
        Instant expiresAt,
        boolean hasPenalty
) {
    public static InspectionResponse from(Inspection inspection, String reason, boolean hasPenalty) {
        PurchasedTicket ticket = inspection.getTicket();
        return new InspectionResponse(
                String.valueOf(inspection.getId()),
                inspection.isValid(),
                reason,
                inspection.getRoute() != null ? inspection.getRoute().getId() : null,
                inspection.getRouteShortName(),
                inspection.getInspectedAt(),
                ticket != null ? ticket.getCode() : null,
                ticket != null ? ticket.getTicketType().getName() : null,
                ticket != null ? ticket.getValidatedRouteShortName() : null,
                ticket != null ? ticket.getUser().getEmail() : null,
                ticket != null ? ticket.getValidatedAt() : null,
                ticket != null ? ticket.getExpiresAt() : null,
                hasPenalty
        );
    }
}
