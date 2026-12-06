package pl.pwr.transit.users.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.users.entity.FavoriteStop;
import pl.pwr.transit.users.entity.FavoriteStopId;

import java.util.List;

public interface FavoriteStopRepository extends JpaRepository<FavoriteStop, FavoriteStopId> {

    @Query("select f.id.stopId from FavoriteStop f where f.id.userId = :userId order by f.id.stopId asc")
    List<String> findStopIdsByUserId(@Param("userId") Long userId);
}
