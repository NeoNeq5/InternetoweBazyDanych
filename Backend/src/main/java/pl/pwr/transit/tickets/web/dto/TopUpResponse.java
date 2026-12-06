package pl.pwr.transit.tickets.web.dto;

public record TopUpResponse(
        long balanceCents,
        WalletTransactionResponse transaction
) {
}
