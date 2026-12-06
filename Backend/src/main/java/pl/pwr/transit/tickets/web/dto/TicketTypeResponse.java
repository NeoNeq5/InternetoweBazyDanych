package pl.pwr.transit.tickets.web.dto;

import pl.pwr.transit.tickets.entity.TicketType;
import pl.pwr.transit.tickets.service.MoneyUtils;

public record TicketTypeResponse(
        String id,
        String name,
        long priceCents,
        int validityMinutes,
        boolean active
) {
    public static TicketTypeResponse from(TicketType type) {
        return new TicketTypeResponse(
                String.valueOf(type.getId()),
                type.getName(),
                MoneyUtils.toCents(type.getPrice()),
                type.getValidityMinutes(),
                type.isActive()
        );
    }
}
