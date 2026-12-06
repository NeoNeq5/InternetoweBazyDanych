package pl.pwr.transit.tickets.web;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.pwr.transit.tickets.service.InspectorService;
import pl.pwr.transit.tickets.web.dto.InspectionResponse;
import pl.pwr.transit.tickets.web.dto.InspectorPenaltyResponse;
import pl.pwr.transit.tickets.web.dto.IssuePenaltyRequest;
import pl.pwr.transit.tickets.web.dto.VerifyTicketRequest;
import pl.pwr.transit.users.security.AuthenticatedUser;

import java.util.List;

@RestController
@RequestMapping("/api/inspector")
public class InspectorController {

    private final InspectorService inspectorService;

    public InspectorController(InspectorService inspectorService) {
        this.inspectorService = inspectorService;
    }

    @PostMapping("/verify")
    public InspectionResponse verifyTicket(
            @AuthenticationPrincipal AuthenticatedUser inspector,
            @Valid @RequestBody VerifyTicketRequest request
    ) {
        return inspectorService.verifyTicket(inspector.id(), request.code(), request.routeId());
    }

    @GetMapping("/inspections")
    public List<InspectionResponse> inspections(@AuthenticationPrincipal AuthenticatedUser inspector) {
        return inspectorService.listInspections(inspector.id());
    }

    @GetMapping("/penalties")
    public List<InspectorPenaltyResponse> penalties(@AuthenticationPrincipal AuthenticatedUser inspector) {
        return inspectorService.listPenalties(inspector.id());
    }

    @PostMapping("/penalties")
    public ResponseEntity<InspectorPenaltyResponse> issuePenalty(
            @AuthenticationPrincipal AuthenticatedUser inspector,
            @Valid @RequestBody IssuePenaltyRequest request
    ) {
        InspectorPenaltyResponse response = inspectorService.issuePenalty(inspector.id(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/penalties/{penaltyId}/cancel")
    public InspectorPenaltyResponse cancelPenalty(
            @AuthenticationPrincipal AuthenticatedUser inspector,
            @PathVariable Long penaltyId
    ) {
        return inspectorService.cancelPenalty(inspector.id(), penaltyId);
    }
}
