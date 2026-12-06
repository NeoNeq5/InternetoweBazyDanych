package pl.pwr.transit.tickets.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.pwr.transit.config.ApiException;
import pl.pwr.transit.tickets.entity.Inspection;
import pl.pwr.transit.tickets.entity.Penalty;
import pl.pwr.transit.tickets.entity.PenaltyStatus;
import pl.pwr.transit.tickets.entity.PurchasedTicket;
import pl.pwr.transit.tickets.repository.InspectionRepository;
import pl.pwr.transit.tickets.repository.PenaltyRepository;
import pl.pwr.transit.tickets.repository.PurchasedTicketRepository;
import pl.pwr.transit.tickets.web.dto.InspectionResponse;
import pl.pwr.transit.tickets.web.dto.InspectorPenaltyResponse;
import pl.pwr.transit.tickets.web.dto.IssuePenaltyRequest;
import pl.pwr.transit.transit.entity.Route;
import pl.pwr.transit.transit.repository.RouteRepository;
import pl.pwr.transit.users.entity.User;
import pl.pwr.transit.users.repository.UserRepository;
import pl.pwr.transit.users.service.AuthService;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class InspectorService {

    private final InspectionRepository inspectionRepository;
    private final PenaltyRepository penaltyRepository;
    private final PurchasedTicketRepository purchasedTicketRepository;
    private final RouteRepository routeRepository;
    private final UserRepository userRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public InspectorService(
            InspectionRepository inspectionRepository,
            PenaltyRepository penaltyRepository,
            PurchasedTicketRepository purchasedTicketRepository,
            RouteRepository routeRepository,
            UserRepository userRepository
    ) {
        this.inspectionRepository = inspectionRepository;
        this.penaltyRepository = penaltyRepository;
        this.purchasedTicketRepository = purchasedTicketRepository;
        this.routeRepository = routeRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public InspectionResponse verifyTicket(Long inspectorId, String rawCode, String rawRouteId) {
        String code = rawCode == null ? "" : rawCode.trim();
        String routeId = rawRouteId == null ? "" : rawRouteId.trim();

        Route route = routeRepository.findById(routeId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Wybrana linia nie istnieje."));

        PurchasedTicket ticket = purchasedTicketRepository.findByCodeIgnoreCase(code).orElse(null);
        Instant now = Instant.now();

        boolean isValid;
        String reason;
        if (ticket == null) {
            isValid = false;
            reason = "Nie znaleziono biletu o podanym kodzie.";
        } else if (ticket.getValidatedAt() == null) {
            isValid = false;
            reason = "Bilet nie został skasowany.";
        } else if (ticket.getExpiresAt() == null || !ticket.getExpiresAt().isAfter(now)) {
            isValid = false;
            reason = "Bilet stracił ważność.";
        } else {
            isValid = true;
            reason = "Bilet jest ważny.";
        }

        Inspection inspection = new Inspection();
        inspection.setInspector(userRepository.getReferenceById(inspectorId));
        inspection.setTicket(ticket);
        inspection.setRoute(route);
        inspection.setRouteShortName(route.getShortName());
        inspection.setInspectedAt(now);
        inspection.setValid(isValid);

        Inspection saved = inspectionRepository.save(inspection);
        return InspectionResponse.from(saved, reason, false);
    }

    @Transactional
    public InspectorPenaltyResponse issuePenalty(Long inspectorId, IssuePenaltyRequest request) {
        Instant now = Instant.now();
        Inspection inspection;

        if (request.inspectionId() != null) {
            inspection = inspectionRepository.findByIdAndInspectorId(request.inspectionId(), inspectorId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Nie znaleziono kontroli."));
            if (inspection.isValid()) {
                throw new ApiException(HttpStatus.CONFLICT, "Nie można wystawić mandatu dla ważnego biletu.");
            }
            if (penaltyRepository.existsByInspectionId(inspection.getId())) {
                throw new ApiException(HttpStatus.CONFLICT, "Dla tej kontroli mandat został już wystawiony.");
            }
        } else {
            String routeId = request.routeId() == null ? "" : request.routeId().trim();
            if (routeId.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Wybierz linię, na której wystawiasz mandat.");
            }
            Route route = routeRepository.findById(routeId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Wybrana linia nie istnieje."));

            Inspection created = new Inspection();
            created.setInspector(userRepository.getReferenceById(inspectorId));
            created.setTicket(null);
            created.setRoute(route);
            created.setRouteShortName(route.getShortName());
            created.setInspectedAt(now);
            created.setValid(false);
            inspection = inspectionRepository.save(created);
        }

        String rawEmail = request.passengerEmail() == null ? "" : request.passengerEmail().trim();
        User passenger = null;
        if (!rawEmail.isEmpty()) {
            String normalized = AuthService.normalizeEmail(rawEmail);
            passenger = userRepository.findByEmailIgnoreCase(normalized)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND,
                            "Nie znaleziono konta pasażera o adresie " + normalized + "."
                    ));
        } else if (inspection.getTicket() != null) {
            passenger = inspection.getTicket().getUser();
        }

        String offenderName = blankToNull(request.offenderFullName());
        String offenderDoc = blankToNull(request.offenderDocumentId());
        if (passenger == null && offenderName == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Podaj e-mail konta pasażera lub imię i nazwisko osoby."
            );
        }

        Penalty penalty = new Penalty();
        penalty.setInspection(inspection);
        penalty.setUser(passenger);
        penalty.setPenaltyNumber(generateUniquePenaltyNumber(now));
        penalty.setOffenderFullName(offenderName);
        penalty.setOffenderDocumentId(offenderDoc);
        penalty.setAmount(MoneyUtils.fromCents(request.amountCents()));
        penalty.setStatus(PenaltyStatus.UNPAID);
        penalty.setIssuedAt(now);
        penalty.setDueDate(now.plus(request.dueDays(), ChronoUnit.DAYS));

        Penalty saved = penaltyRepository.save(penalty);
        return InspectorPenaltyResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<InspectionResponse> listInspections(Long inspectorId) {
        Set<Long> penalizedInspectionIds = new HashSet<>(
                penaltyRepository.findInspectionIdsWithPenaltyByInspectorId(inspectorId)
        );
        return inspectionRepository.findByInspectorIdOrderByInspectedAtDesc(inspectorId)
                .stream()
                .map(inspection -> InspectionResponse.from(
                        inspection,
                        inspection.isValid()
                                ? "Bilet ważny"
                                : (inspection.getTicket() == null ? "Brak biletu" : "Bilet nieważny"),
                        penalizedInspectionIds.contains(inspection.getId())
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InspectorPenaltyResponse> listPenalties(Long inspectorId) {
        return penaltyRepository.findByInspectorIdOrderByIssuedAtDesc(inspectorId)
                .stream()
                .map(InspectorPenaltyResponse::from)
                .toList();
    }

    @Transactional
    public InspectorPenaltyResponse cancelPenalty(Long inspectorId, Long penaltyId) {
        Penalty penalty = penaltyRepository.findByIdAndInspectorId(penaltyId, inspectorId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Nie znaleziono mandatu."));
        if (penalty.getStatus() != PenaltyStatus.UNPAID) {
            throw new ApiException(HttpStatus.CONFLICT, "Można anulować tylko nieopłacony mandat.");
        }
        penalty.setStatus(PenaltyStatus.CANCELLED);
        return InspectorPenaltyResponse.from(penaltyRepository.save(penalty));
    }

    private String generateUniquePenaltyNumber(Instant now) {
        int year = Year.from(now.atZone(ZoneOffset.UTC)).getValue();
        for (int attempt = 0; attempt < 20; attempt++) {
            int number = 10000 + secureRandom.nextInt(90000);
            String candidate = "WR/" + year + "/" + number;
            if (!penaltyRepository.existsByPenaltyNumber(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Nie udało się wygenerować unikalnego numeru mandatu.");
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
