package pl.pwr.transit.transit.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.transit.entity.VehiclePosition;

import java.time.Instant;
import java.util.List;

public interface VehiclePositionRepository extends JpaRepository<VehiclePosition, Long> {

    /** Recent history, newest first per vehicle course. */
    List<VehiclePosition> findByFetchedAtGreaterThanEqualOrderByMpkCourseIdAscFetchedAtDesc(Instant since);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from VehiclePosition vp where vp.fetchedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
