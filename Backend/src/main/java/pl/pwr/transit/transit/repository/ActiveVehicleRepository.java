package pl.pwr.transit.transit.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.transit.entity.ActiveVehicle;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ActiveVehicleRepository extends JpaRepository<ActiveVehicle, Long> {

    List<ActiveVehicle> findAllByOrderByLineAscMpkCourseIdAsc();

    List<ActiveVehicle> findByRouteIdOrderByMpkCourseIdAsc(String routeId);

    List<ActiveVehicle> findByRouteIdInOrderByLineAscMpkCourseIdAsc(Collection<String> routeIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from ActiveVehicle v where v.updatedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
