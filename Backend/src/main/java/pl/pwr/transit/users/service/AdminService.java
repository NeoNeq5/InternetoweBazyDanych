package pl.pwr.transit.users.service;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.pwr.transit.config.ApiException;
import pl.pwr.transit.tickets.entity.TicketType;
import pl.pwr.transit.tickets.repository.TicketTypeRepository;
import pl.pwr.transit.tickets.service.MoneyUtils;
import pl.pwr.transit.tickets.web.dto.SaveTicketTypeRequest;
import pl.pwr.transit.tickets.web.dto.TicketTypeResponse;
import pl.pwr.transit.users.entity.User;
import pl.pwr.transit.users.entity.UserRole;
import pl.pwr.transit.users.repository.UserRepository;
import pl.pwr.transit.users.web.dto.AdminUserResponse;

import java.math.BigDecimal;
import java.util.List;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminService(
            UserRepository userRepository,
            TicketTypeRepository ticketTypeRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.ticketTypeRepository = ticketTypeRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<AdminUserResponse> listUsers() {
        return userRepository.findAllByOrderByIdAsc()
                .stream()
                .map(AdminUserResponse::from)
                .toList();
    }

    @Transactional
    public AdminUserResponse createInspector(String rawEmail, String rawPassword) {
        String email = AuthService.normalizeEmail(rawEmail);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Konto z tym adresem e-mail już istnieje.");
        }

        User inspector = new User();
        inspector.setEmail(email);
        inspector.setPasswordHash(passwordEncoder.encode(rawPassword));
        inspector.setRole(UserRole.INSPECTOR);
        inspector.setWalletBalance(BigDecimal.ZERO.setScale(2));
        return AdminUserResponse.from(userRepository.save(inspector));
    }

    @Transactional
    public AdminUserResponse updateUserRole(Long adminId, Long targetUserId, UserRole newRole) {
        if (adminId.equals(targetUserId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Nie możesz zmienić roli własnego konta.");
        }
        if (newRole == UserRole.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Z tego panelu można nadawać wyłącznie rolę pasażera lub kontrolera.");
        }

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Nie znaleziono użytkownika."));
        if (user.getRole() == UserRole.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Nie można zmienić roli konta administratora.");
        }

        user.setRole(newRole);
        return AdminUserResponse.from(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public List<TicketTypeResponse> listAllTicketTypes() {
        return ticketTypeRepository.findAllByOrderByValidityMinutesAscPriceAsc()
                .stream()
                .map(TicketTypeResponse::from)
                .toList();
    }

    @Transactional
    public TicketTypeResponse createTicketType(SaveTicketTypeRequest request) {
        TicketType type = new TicketType();
        type.setName(request.name().trim());
        type.setPrice(MoneyUtils.fromCents(request.priceCents()));
        type.setValidityMinutes(request.validityMinutes());
        type.setActive(request.active());
        return TicketTypeResponse.from(ticketTypeRepository.save(type));
    }

    @Transactional
    public TicketTypeResponse updateTicketType(Long ticketTypeId, SaveTicketTypeRequest request) {
        TicketType type = ticketTypeRepository.findById(ticketTypeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Nie znaleziono rodzaju biletu."));
        type.setName(request.name().trim());
        type.setPrice(MoneyUtils.fromCents(request.priceCents()));
        type.setValidityMinutes(request.validityMinutes());
        type.setActive(request.active());
        return TicketTypeResponse.from(ticketTypeRepository.save(type));
    }
}
