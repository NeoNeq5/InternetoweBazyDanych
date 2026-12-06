package pl.pwr.transit.tickets.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.tickets.entity.WalletTransaction;

import java.util.List;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

    @Query("""
            select tx from WalletTransaction tx
            left join fetch tx.ticket
            left join fetch tx.penalty
            where tx.user.id = :userId
            order by tx.createdAt desc, tx.id desc
            """)
    List<WalletTransaction> findByUserIdOrderByCreatedAtDesc(@Param("userId") Long userId);
}
