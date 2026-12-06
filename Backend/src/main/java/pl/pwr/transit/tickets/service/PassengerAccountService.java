package pl.pwr.transit.tickets.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.pwr.transit.config.ApiException;
import pl.pwr.transit.tickets.entity.Penalty;
import pl.pwr.transit.tickets.entity.PenaltyStatus;
import pl.pwr.transit.tickets.entity.PurchasedTicket;
import pl.pwr.transit.tickets.entity.TicketType;
import pl.pwr.transit.tickets.entity.TransactionType;
import pl.pwr.transit.tickets.entity.WalletTransaction;
import pl.pwr.transit.tickets.repository.PenaltyRepository;
import pl.pwr.transit.tickets.repository.PurchasedTicketRepository;
import pl.pwr.transit.tickets.repository.TicketTypeRepository;
import pl.pwr.transit.tickets.repository.WalletTransactionRepository;
import pl.pwr.transit.tickets.web.dto.AccountStateResponse;
import pl.pwr.transit.tickets.web.dto.PayPenaltyResponse;
import pl.pwr.transit.tickets.web.dto.PenaltyResponse;
import pl.pwr.transit.tickets.web.dto.PurchaseTicketResponse;
import pl.pwr.transit.tickets.web.dto.PurchasedTicketResponse;
import pl.pwr.transit.tickets.web.dto.SearchEntryResponse;
import pl.pwr.transit.tickets.web.dto.TicketTypeResponse;
import pl.pwr.transit.tickets.web.dto.TopUpResponse;
import pl.pwr.transit.tickets.web.dto.WalletTransactionResponse;
import pl.pwr.transit.transit.entity.Route;
import pl.pwr.transit.transit.entity.Stop;
import pl.pwr.transit.transit.repository.RouteRepository;
import pl.pwr.transit.transit.repository.StopRepository;
import pl.pwr.transit.users.entity.FavoriteStop;
import pl.pwr.transit.users.entity.FavoriteStopId;
import pl.pwr.transit.users.entity.SearchHistory;
import pl.pwr.transit.users.entity.User;
import pl.pwr.transit.users.repository.FavoriteStopRepository;
import pl.pwr.transit.users.repository.SearchHistoryRepository;
import pl.pwr.transit.users.repository.UserRepository;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class PassengerAccountService {

    private static final int MAX_RECENT_SEARCHES = 8;
    private static final Locale PL = Locale.forLanguageTag("pl-PL");

    private final UserRepository userRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final PurchasedTicketRepository purchasedTicketRepository;
    private final WalletTransactionRepository walletTransactionRepository;
    private final PenaltyRepository penaltyRepository;
    private final FavoriteStopRepository favoriteStopRepository;
    private final SearchHistoryRepository searchHistoryRepository;
    private final RouteRepository routeRepository;
    private final StopRepository stopRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public PassengerAccountService(
            UserRepository userRepository,
            TicketTypeRepository ticketTypeRepository,
            PurchasedTicketRepository purchasedTicketRepository,
            WalletTransactionRepository walletTransactionRepository,
            PenaltyRepository penaltyRepository,
            FavoriteStopRepository favoriteStopRepository,
            SearchHistoryRepository searchHistoryRepository,
            RouteRepository routeRepository,
            StopRepository stopRepository
    ) {
        this.userRepository = userRepository;
        this.ticketTypeRepository = ticketTypeRepository;
        this.purchasedTicketRepository = purchasedTicketRepository;
        this.walletTransactionRepository = walletTransactionRepository;
        this.penaltyRepository = penaltyRepository;
        this.favoriteStopRepository = favoriteStopRepository;
        this.searchHistoryRepository = searchHistoryRepository;
        this.routeRepository = routeRepository;
        this.stopRepository = stopRepository;
    }

    @Transactional(readOnly = true)
    public AccountStateResponse getAccountState(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Konto nie istnieje."));

        List<TicketTypeResponse> ticketTypes = listTicketTypes();
        List<PurchasedTicketResponse> tickets = purchasedTicketRepository.findByUserIdOrderByPurchasedAtDesc(userId)
                .stream()
                .map(PurchasedTicketResponse::from)
                .toList();
        List<WalletTransactionResponse> transactions = walletTransactionRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(WalletTransactionResponse::from)
                .toList();
        List<PenaltyResponse> penalties = penaltyRepository.findByUserIdOrderByIssuedAtDesc(userId)
                .stream()
                .map(PenaltyResponse::from)
                .toList();
        List<String> favoriteStopIds = favoriteStopRepository.findStopIdsByUserId(userId);
        List<SearchEntryResponse> searches = recentSearches(userId);

        return new AccountStateResponse(
                user.getEmail(),
                user.getRole().name(),
                MoneyUtils.toCents(user.getWalletBalance()),
                ticketTypes,
                tickets,
                transactions,
                penalties,
                favoriteStopIds,
                searches
        );
    }

    @Transactional(readOnly = true)
    public List<TicketTypeResponse> listTicketTypes() {
        return ticketTypeRepository.findByActiveTrueOrderByValidityMinutesAscPriceAsc()
                .stream()
                .map(TicketTypeResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PurchasedTicketResponse> listTickets(Long userId) {
        return purchasedTicketRepository.findByUserIdOrderByPurchasedAtDesc(userId)
                .stream()
                .map(PurchasedTicketResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WalletTransactionResponse> listTransactions(Long userId) {
        return walletTransactionRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(WalletTransactionResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PenaltyResponse> listPenalties(Long userId) {
        return penaltyRepository.findByUserIdOrderByIssuedAtDesc(userId)
                .stream()
                .map(PenaltyResponse::from)
                .toList();
    }

    @Transactional
    public TopUpResponse topUp(Long userId, long amountCents) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Konto nie istnieje."));

        BigDecimal amount = MoneyUtils.fromCents(amountCents);
        user.setWalletBalance(user.getWalletBalance().add(amount));
        userRepository.save(user);

        WalletTransaction transaction = new WalletTransaction();
        transaction.setUser(user);
        transaction.setType(TransactionType.TOP_UP);
        transaction.setAmount(amount);
        transaction.setCreatedAt(Instant.now());
        WalletTransaction saved = walletTransactionRepository.save(transaction);

        return new TopUpResponse(
                MoneyUtils.toCents(user.getWalletBalance()),
                WalletTransactionResponse.from(saved)
        );
    }

    @Transactional
    public PurchaseTicketResponse purchaseTicket(Long userId, Long ticketTypeId) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Konto nie istnieje."));

        TicketType ticketType = ticketTypeRepository.findById(ticketTypeId)
                .filter(TicketType::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Ta taryfa jest wyłączona."));

        BigDecimal price = ticketType.getPrice();
        if (user.getWalletBalance().compareTo(price) < 0) {
            BigDecimal shortfall = price.subtract(user.getWalletBalance());
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Na bilet „" + ticketType.getName() + "” brakuje " + formatPln(shortfall) + "."
            );
        }

        Instant now = Instant.now();
        user.setWalletBalance(user.getWalletBalance().subtract(price));
        userRepository.save(user);

        PurchasedTicket ticket = new PurchasedTicket();
        ticket.setUser(user);
        ticket.setTicketType(ticketType);
        ticket.setCode(generateUniqueTicketCode());
        ticket.setPricePaid(price);
        ticket.setPurchasedAt(now);
        PurchasedTicket savedTicket = purchasedTicketRepository.save(ticket);

        WalletTransaction transaction = new WalletTransaction();
        transaction.setUser(user);
        transaction.setType(TransactionType.TICKET_PURCHASE);
        transaction.setTicket(savedTicket);
        transaction.setAmount(price.negate());
        transaction.setCreatedAt(now);
        WalletTransaction savedTransaction = walletTransactionRepository.save(transaction);

        return new PurchaseTicketResponse(
                MoneyUtils.toCents(user.getWalletBalance()),
                PurchasedTicketResponse.from(savedTicket),
                WalletTransactionResponse.from(savedTransaction)
        );
    }

    @Transactional
    public PurchasedTicketResponse validateTicket(Long userId, Long ticketId, String rawRouteId) {
        PurchasedTicket ticket = purchasedTicketRepository.findByIdAndUserId(ticketId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Nie znaleziono biletu."));

        if (ticket.getValidatedAt() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "Ten bilet został już skasowany.");
        }

        String routeId = rawRouteId == null ? "" : rawRouteId.trim();
        if (routeId.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Wybierz linię, na której kasujesz bilet.");
        }

        Route route = routeRepository.findById(routeId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Wybrana linia nie istnieje."));

        Instant now = Instant.now();
        Instant expiresAt = now.plus(ticket.getTicketType().getValidityMinutes(), ChronoUnit.MINUTES);
        ticket.setValidatedRoute(route);
        ticket.setValidatedRouteShortName(route.getShortName());
        ticket.setValidatedAt(now);
        ticket.setExpiresAt(expiresAt);

        PurchasedTicket saved = purchasedTicketRepository.save(ticket);
        return PurchasedTicketResponse.from(saved);
    }

    @Transactional
    public PayPenaltyResponse payPenalty(Long userId, Long penaltyId) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Konto nie istnieje."));

        Penalty penalty = penaltyRepository.findByIdAndUserId(penaltyId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Nie znaleziono mandatu."));

        if (penalty.getStatus() != PenaltyStatus.UNPAID) {
            throw new ApiException(HttpStatus.CONFLICT, "Ten mandat nie wymaga opłaty.");
        }

        BigDecimal amount = penalty.getAmount();
        if (user.getWalletBalance().compareTo(amount) < 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Mandat " + penalty.getPenaltyNumber() + " wynosi " + formatPln(amount)
                            + ". Na koncie jest " + formatPln(user.getWalletBalance()) + "."
            );
        }

        Instant now = Instant.now();
        user.setWalletBalance(user.getWalletBalance().subtract(amount));
        userRepository.save(user);

        penalty.setStatus(PenaltyStatus.PAID);
        Penalty savedPenalty = penaltyRepository.save(penalty);

        WalletTransaction transaction = new WalletTransaction();
        transaction.setUser(user);
        transaction.setType(TransactionType.PENALTY_PAYMENT);
        transaction.setPenalty(savedPenalty);
        transaction.setAmount(amount.negate());
        transaction.setCreatedAt(now);
        WalletTransaction savedTransaction = walletTransactionRepository.save(transaction);

        return new PayPenaltyResponse(
                MoneyUtils.toCents(user.getWalletBalance()),
                PenaltyResponse.from(savedPenalty),
                WalletTransactionResponse.from(savedTransaction)
        );
    }

    @Transactional
    public List<String> addFavoriteStop(Long userId, String stopId) {
        FavoriteStopId id = new FavoriteStopId(userId, stopId);
        if (!favoriteStopRepository.existsById(id)) {
            User user = userRepository.getReferenceById(userId);
            Stop stop = stopRepository.findById(stopId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Nie znaleziono przystanku."));
            FavoriteStop favorite = new FavoriteStop();
            favorite.setId(id);
            favorite.setUser(user);
            favorite.setStop(stop);
            favoriteStopRepository.save(favorite);
        }
        return favoriteStopRepository.findStopIdsByUserId(userId);
    }

    @Transactional
    public List<String> removeFavoriteStop(Long userId, String stopId) {
        FavoriteStopId id = new FavoriteStopId(userId, stopId);
        if (favoriteStopRepository.existsById(id)) {
            favoriteStopRepository.deleteById(id);
        }
        return favoriteStopRepository.findStopIdsByUserId(userId);
    }

    @Transactional
    public List<SearchEntryResponse> recordSearch(Long userId, String rawQuery) {
        String query = rawQuery == null ? "" : rawQuery.trim();
        if (!query.isEmpty()) {
            SearchHistory entry = new SearchHistory();
            entry.setUser(userRepository.getReferenceById(userId));
            entry.setQuery(query);
            entry.setSearchedAt(Instant.now());
            searchHistoryRepository.save(entry);
        }
        return recentSearches(userId);
    }

    private List<SearchEntryResponse> recentSearches(Long userId) {
        List<SearchHistory> raw = searchHistoryRepository.findTop30ByUserIdOrderBySearchedAtDesc(userId);
        List<SearchEntryResponse> distinct = new ArrayList<>(MAX_RECENT_SEARCHES);
        Set<String> seen = new HashSet<>();
        for (SearchHistory entry : raw) {
            String key = entry.getQuery().toLowerCase(PL);
            if (seen.add(key)) {
                distinct.add(SearchEntryResponse.from(entry));
                if (distinct.size() >= MAX_RECENT_SEARCHES) {
                    break;
                }
            }
        }
        return distinct;
    }

    private String generateUniqueTicketCode() {
        byte[] bytes = new byte[3];
        for (int attempt = 0; attempt < 20; attempt++) {
            secureRandom.nextBytes(bytes);
            String code = "TR-" + HexFormat.of().withUpperCase().formatHex(bytes);
            if (!purchasedTicketRepository.existsByCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Nie udało się wygenerować unikalnego kodu biletu.");
    }

    private static String formatPln(BigDecimal amount) {
        return String.format(PL, "%.2f zł", amount);
    }
}
