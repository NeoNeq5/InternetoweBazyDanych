package pl.pwr.transit.tickets.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.tickets.entity.PurchasedTicket;

import java.util.List;
import java.util.Optional;

public interface PurchasedTicketRepository extends JpaRepository<PurchasedTicket, Long> {

    @Query("""
            select t from PurchasedTicket t
            join fetch t.ticketType
            left join fetch t.validatedRoute
            where t.user.id = :userId
            order by t.purchasedAt desc, t.id desc
            """)
    List<PurchasedTicket> findByUserIdOrderByPurchasedAtDesc(@Param("userId") Long userId);

    @Query("""
            select t from PurchasedTicket t
            join fetch t.ticketType
            left join fetch t.validatedRoute
            where t.id = :ticketId and t.user.id = :userId
            """)
    Optional<PurchasedTicket> findByIdAndUserId(@Param("ticketId") Long ticketId, @Param("userId") Long userId);

    @Query("""
            select t from PurchasedTicket t
            join fetch t.ticketType
            join fetch t.user
            left join fetch t.validatedRoute
            where upper(t.code) = upper(:code)
            """)
    Optional<PurchasedTicket> findByCodeIgnoreCase(@Param("code") String code);

    boolean existsByCode(String code);
}
