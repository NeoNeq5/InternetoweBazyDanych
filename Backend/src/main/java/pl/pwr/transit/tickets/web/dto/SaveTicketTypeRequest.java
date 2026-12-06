package pl.pwr.transit.tickets.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SaveTicketTypeRequest(
        @NotBlank(message = "Podaj nazwę biletu.")
        @Size(max = 100, message = "Nazwa biletu jest zbyt długa.")
        String name,

        @Min(value = 100, message = "Cena biletu musi wynosić co najmniej 1,00 zł.")
        @Max(value = 100_000, message = "Cena biletu jest zbyt wysoka.")
        long priceCents,

        @Min(value = 1, message = "Czas ważności musi wynosić co najmniej 1 minutę.")
        @Max(value = 43_200, message = "Czas ważności może wynosić maksymalnie 30 dni (43200 min).")
        int validityMinutes,

        boolean active
) {
}
