package pl.pwr.transit.users.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.pwr.transit.tickets.entity.TransactionType;
import pl.pwr.transit.tickets.entity.WalletTransaction;
import pl.pwr.transit.tickets.repository.WalletTransactionRepository;
import pl.pwr.transit.users.entity.User;
import pl.pwr.transit.users.entity.UserRole;
import pl.pwr.transit.users.repository.UserRepository;

import java.math.BigDecimal;
import java.time.Instant;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@ConditionalOnProperty(name = "transit.demo.seed", havingValue = "true", matchIfMissing = true)
public class DemoAccountSeeder implements ApplicationRunner {

    public static final String INSPECTOR_EMAIL = "kontroler@test.com";
    public static final String PASSENGER_EMAIL = "pasazer@test.com";
    public static final String DEFAULT_PASSWORD = "test1234";

    private final UserRepository userRepository;
    private final WalletTransactionRepository walletTransactionRepository;
    private final PasswordEncoder passwordEncoder;

    public DemoAccountSeeder(
            UserRepository userRepository,
            WalletTransactionRepository walletTransactionRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.walletTransactionRepository = walletTransactionRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!userRepository.existsByEmailIgnoreCase(INSPECTOR_EMAIL)) {
            User inspector = new User();
            inspector.setEmail(INSPECTOR_EMAIL);
            inspector.setPasswordHash(passwordEncoder.encode(DEFAULT_PASSWORD));
            inspector.setRole(UserRole.INSPECTOR);
            inspector.setWalletBalance(BigDecimal.ZERO.setScale(2));
            userRepository.save(inspector);
        }

        if (!userRepository.existsByEmailIgnoreCase(PASSENGER_EMAIL)) {
            BigDecimal initialBalance = new BigDecimal("40.00");

            User passenger = new User();
            passenger.setEmail(PASSENGER_EMAIL);
            passenger.setPasswordHash(passwordEncoder.encode(DEFAULT_PASSWORD));
            passenger.setRole(UserRole.PASSENGER);
            passenger.setWalletBalance(initialBalance);
            User saved = userRepository.save(passenger);

            WalletTransaction topUp = new WalletTransaction();
            topUp.setUser(saved);
            topUp.setType(TransactionType.TOP_UP);
            topUp.setAmount(initialBalance);
            topUp.setCreatedAt(Instant.now());
            walletTransactionRepository.save(topUp);
        }
    }
}
