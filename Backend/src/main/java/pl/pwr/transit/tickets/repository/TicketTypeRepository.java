package pl.pwr.transit.tickets.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pl.pwr.transit.tickets.entity.TicketType;

import java.util.List;

public interface TicketTypeRepository extends JpaRepository<TicketType, Long> {

    List<TicketType> findByActiveTrueOrderByValidityMinutesAscPriceAsc();

    List<TicketType> findAllByOrderByValidityMinutesAscPriceAsc();
}
