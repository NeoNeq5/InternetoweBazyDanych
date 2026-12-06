package pl.pwr.transit.tickets.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record TopUpRequest(
        @Min(value = 100, message = "Minimalna kwota doładowania to 1,00 zł.")
        @Max(value = 100_000, message = "Maksymalna kwota doładowania to 1000,00 zł.")
        long amountCents
) {
}
