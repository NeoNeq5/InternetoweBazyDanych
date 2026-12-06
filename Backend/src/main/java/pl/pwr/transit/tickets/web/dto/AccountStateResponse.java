package pl.pwr.transit.tickets.web.dto;

import java.util.List;

public record AccountStateResponse(
        String email,
        String role,
        long balanceCents,
        List<TicketTypeResponse> ticketTypes,
        List<PurchasedTicketResponse> tickets,
        List<WalletTransactionResponse> transactions,
        List<PenaltyResponse> penalties,
        List<String> favoriteStopIds,
        List<SearchEntryResponse> searches
) {
}
