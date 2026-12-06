package pl.pwr.transit.users.web;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.pwr.transit.tickets.web.dto.SaveTicketTypeRequest;
import pl.pwr.transit.tickets.web.dto.TicketTypeResponse;
import pl.pwr.transit.users.security.AuthenticatedUser;
import pl.pwr.transit.users.service.AdminService;
import pl.pwr.transit.users.web.dto.AdminUserResponse;
import pl.pwr.transit.users.web.dto.CreateInspectorRequest;
import pl.pwr.transit.users.web.dto.UpdateUserRoleRequest;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/users")
    public List<AdminUserResponse> users() {
        return adminService.listUsers();
    }

    @PostMapping("/users/inspector")
    public ResponseEntity<AdminUserResponse> createInspector(
            @Valid @RequestBody CreateInspectorRequest request
    ) {
        AdminUserResponse created = adminService.createInspector(request.email(), request.password());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/users/{userId}/role")
    public AdminUserResponse updateUserRole(
            @AuthenticationPrincipal AuthenticatedUser admin,
            @PathVariable Long userId,
            @Valid @RequestBody UpdateUserRoleRequest request
    ) {
        return adminService.updateUserRole(admin.id(), userId, request.role());
    }

    @GetMapping("/ticket-types")
    public List<TicketTypeResponse> ticketTypes() {
        return adminService.listAllTicketTypes();
    }

    @PostMapping("/ticket-types")
    public ResponseEntity<TicketTypeResponse> createTicketType(
            @Valid @RequestBody SaveTicketTypeRequest request
    ) {
        TicketTypeResponse created = adminService.createTicketType(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/ticket-types/{ticketTypeId}")
    public TicketTypeResponse updateTicketType(
            @PathVariable Long ticketTypeId,
            @Valid @RequestBody SaveTicketTypeRequest request
    ) {
        return adminService.updateTicketType(ticketTypeId, request);
    }
}
