package pl.pwr.transit.transit.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.transit.entity.VehiclePosition;

import java.time.Instant;

public interface VehiclePositionRepository extends JpaRepository<VehiclePosition, Long> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from VehiclePosition vp where vp.fetchedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
