package pl.pwr.transit.tickets.web.dto;

import pl.pwr.transit.tickets.entity.Penalty;
import pl.pwr.transit.tickets.service.MoneyUtils;

import java.time.Instant;

public record InspectorPenaltyResponse(
        String id,
        String inspectionId,
        String penaltyNumber,
        long amountCents,
        String status,
        Instant dueDate,
        Instant issuedAt,
        String routeShortName,
        String passengerEmail,
        String offenderFullName,
        String offenderDocumentId
) {
    public static InspectorPenaltyResponse from(Penalty penalty) {
        return new InspectorPenaltyResponse(
                String.valueOf(penalty.getId()),
                String.valueOf(penalty.getInspection().getId()),
                penalty.getPenaltyNumber(),
                MoneyUtils.toCents(penalty.getAmount()),
                penalty.getStatus().name(),
                penalty.getDueDate(),
                penalty.getIssuedAt(),
                penalty.getInspection().getRouteShortName(),
                penalty.getUser() != null ? penalty.getUser().getEmail() : null,
                penalty.getOffenderFullName(),
                penalty.getOffenderDocumentId()
        );
    }
}
