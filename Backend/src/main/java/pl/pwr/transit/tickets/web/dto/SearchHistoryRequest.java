package pl.pwr.transit.tickets.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SearchHistoryRequest(
        @NotBlank(message = "Wpisz frazę wyszukiwania.")
        @Size(max = 200, message = "Fraza wyszukiwania jest zbyt długa.")
        String query
) {
}
