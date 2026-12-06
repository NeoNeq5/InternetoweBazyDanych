package pl.pwr.transit.users.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pl.pwr.transit.users.entity.SearchHistory;

import java.util.List;

public interface SearchHistoryRepository extends JpaRepository<SearchHistory, Long> {

    List<SearchHistory> findTop30ByUserIdOrderBySearchedAtDesc(Long userId);
}
