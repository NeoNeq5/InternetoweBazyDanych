package pl.pwr.transit.tickets.web.dto;

import pl.pwr.transit.tickets.entity.Penalty;
import pl.pwr.transit.tickets.service.MoneyUtils;

import java.time.Instant;

public record PenaltyResponse(
        String id,
        String penaltyNumber,
        long amountCents,
        String status,
        Instant dueDate,
        Instant issuedAt,
        String routeShortName,
        boolean validTicket
) {
    public static PenaltyResponse from(Penalty penalty) {
        String routeShortName = penalty.getInspection() != null && penalty.getInspection().getRouteShortName() != null
                ? penalty.getInspection().getRouteShortName()
                : "";
        boolean validTicket = penalty.getInspection() != null && penalty.getInspection().isValid();
        return new PenaltyResponse(
                String.valueOf(penalty.getId()),
                penalty.getPenaltyNumber(),
                MoneyUtils.toCents(penalty.getAmount()),
                penalty.getStatus().name(),
                penalty.getDueDate(),
                penalty.getIssuedAt(),
                routeShortName,
                validTicket
        );
    }
}
