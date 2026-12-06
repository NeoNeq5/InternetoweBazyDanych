package pl.pwr.transit.tickets.web.dto;

import pl.pwr.transit.tickets.entity.WalletTransaction;
import pl.pwr.transit.tickets.service.MoneyUtils;

import java.time.Instant;

public record WalletTransactionResponse(
        String id,
        String type,
        long amountCents,
        Instant createdAt,
        String ticketId,
        String penaltyId
) {
    public static WalletTransactionResponse from(WalletTransaction tx) {
        return new WalletTransactionResponse(
                String.valueOf(tx.getId()),
                tx.getType().name(),
                MoneyUtils.toCents(tx.getAmount()),
                tx.getCreatedAt(),
                tx.getTicket() != null ? String.valueOf(tx.getTicket().getId()) : null,
                tx.getPenalty() != null ? String.valueOf(tx.getPenalty().getId()) : null
        );
    }
}
