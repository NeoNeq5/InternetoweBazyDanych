package pl.pwr.transit.tickets.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record IssuePenaltyRequest(
        Long inspectionId,
        String routeId,
        String passengerEmail,
        String offenderFullName,
        String offenderDocumentId,

        @Min(value = 100, message = "Kwota mandatu musi wynosić co najmniej 1,00 zł.")
        @Max(value = 500_000, message = "Kwota mandatu jest zbyt wysoka.")
        long amountCents,

        @Min(value = 1, message = "Termin płatności musi wynosić co najmniej 1 dzień.")
        @Max(value = 90, message = "Termin płatności może wynosić maksymalnie 90 dni.")
        int dueDays
) {
}
