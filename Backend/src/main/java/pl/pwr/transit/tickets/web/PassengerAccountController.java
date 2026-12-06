package pl.pwr.transit.tickets.web;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.pwr.transit.tickets.service.PassengerAccountService;
import pl.pwr.transit.tickets.web.dto.AccountStateResponse;
import pl.pwr.transit.tickets.web.dto.PayPenaltyResponse;
import pl.pwr.transit.tickets.web.dto.PenaltyResponse;
import pl.pwr.transit.tickets.web.dto.PurchaseTicketRequest;
import pl.pwr.transit.tickets.web.dto.PurchaseTicketResponse;
import pl.pwr.transit.tickets.web.dto.PurchasedTicketResponse;
import pl.pwr.transit.tickets.web.dto.SearchEntryResponse;
import pl.pwr.transit.tickets.web.dto.SearchHistoryRequest;
import pl.pwr.transit.tickets.web.dto.TicketTypeResponse;
import pl.pwr.transit.tickets.web.dto.TopUpRequest;
import pl.pwr.transit.tickets.web.dto.TopUpResponse;
import pl.pwr.transit.tickets.web.dto.ValidateTicketRequest;
import pl.pwr.transit.tickets.web.dto.WalletTransactionResponse;
import pl.pwr.transit.users.security.AuthenticatedUser;

import java.util.List;

@RestController
@RequestMapping("/api")
public class PassengerAccountController {

    private final PassengerAccountService accountService;

    public PassengerAccountController(PassengerAccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/account")
    public AccountStateResponse account(@AuthenticationPrincipal AuthenticatedUser user) {
        return accountService.getAccountState(user.id());
    }

    @GetMapping("/tickets/types")
    public List<TicketTypeResponse> ticketTypes() {
        return accountService.listTicketTypes();
    }

    @GetMapping("/tickets")
    public List<PurchasedTicketResponse> tickets(@AuthenticationPrincipal AuthenticatedUser user) {
        return accountService.listTickets(user.id());
    }

    @PostMapping("/tickets/purchase")
    public ResponseEntity<PurchaseTicketResponse> purchaseTicket(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody PurchaseTicketRequest request
    ) {
        PurchaseTicketResponse response = accountService.purchaseTicket(user.id(), request.ticketTypeId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/tickets/{ticketId}/validate")
    public PurchasedTicketResponse validateTicket(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable Long ticketId,
            @Valid @RequestBody ValidateTicketRequest request
    ) {
        return accountService.validateTicket(user.id(), ticketId, request.routeId());
    }

    @GetMapping("/wallet/transactions")
    public List<WalletTransactionResponse> transactions(@AuthenticationPrincipal AuthenticatedUser user) {
        return accountService.listTransactions(user.id());
    }

    @PostMapping("/wallet/top-up")
    public ResponseEntity<TopUpResponse> topUp(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody TopUpRequest request
    ) {
        TopUpResponse response = accountService.topUp(user.id(), request.amountCents());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/penalties")
    public List<PenaltyResponse> penalties(@AuthenticationPrincipal AuthenticatedUser user) {
        return accountService.listPenalties(user.id());
    }

    @PostMapping("/penalties/{penaltyId}/pay")
    public PayPenaltyResponse payPenalty(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable Long penaltyId
    ) {
        return accountService.payPenalty(user.id(), penaltyId);
    }

    @PostMapping("/favorites/{stopId}")
    public List<String> addFavorite(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String stopId
    ) {
        return accountService.addFavoriteStop(user.id(), stopId);
    }

    @DeleteMapping("/favorites/{stopId}")
    public List<String> removeFavorite(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String stopId
    ) {
        return accountService.removeFavoriteStop(user.id(), stopId);
    }

    @PostMapping("/search-history")
    public List<SearchEntryResponse> recordSearch(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody SearchHistoryRequest request
    ) {
        return accountService.recordSearch(user.id(), request.query());
    }
}
