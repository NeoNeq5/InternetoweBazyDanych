package pl.pwr.transit.tickets.web.dto;

public record PurchaseTicketResponse(
        long balanceCents,
        PurchasedTicketResponse ticket,
        WalletTransactionResponse transaction
) {
}
