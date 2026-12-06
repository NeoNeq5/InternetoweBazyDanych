package pl.pwr.transit.tickets.web.dto;

public record PayPenaltyResponse(
        long balanceCents,
        PenaltyResponse penalty,
        WalletTransactionResponse transaction
) {
}
