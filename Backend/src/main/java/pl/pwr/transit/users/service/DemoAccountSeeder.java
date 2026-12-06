package pl.pwr.transit.users.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
@ConditionalOnProperty(name = "transit.demo.seed", havingValue = "true", matchIfMissing = true)
public class DemoAccountSeeder implements ApplicationRunner {

    public static final String DEMO_EMAIL = "anna.kowalska@pwr.edu.pl";
    public static final String DEMO_PASSWORD = "haslo1234";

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
        if (userRepository.existsByEmailIgnoreCase(DEMO_EMAIL)) {
            return;
        }
        BigDecimal initialBalance = new BigDecimal("40.00");

        User demo = new User();
        demo.setEmail(DEMO_EMAIL);
        demo.setPasswordHash(passwordEncoder.encode(DEMO_PASSWORD));
        demo.setRole(UserRole.PASSENGER);
        demo.setWalletBalance(initialBalance);
        User saved = userRepository.save(demo);

        WalletTransaction topUp = new WalletTransaction();
        topUp.setUser(saved);
        topUp.setType(TransactionType.TOP_UP);
        topUp.setAmount(initialBalance);
        topUp.setCreatedAt(Instant.now());
        walletTransactionRepository.save(topUp);
    }
}
