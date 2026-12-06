package pl.pwr.transit.transit.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.transit.entity.Stop;

import java.util.Collection;
import java.util.List;

public interface StopRepository extends JpaRepository<Stop, String> {

    /**
     * Active stops with poles at identical coordinates merged: only each group's canonical stop
     * (see the {@code stop_groups} view) is returned.
     */
    @Query(value = """
            select s.*
            from stops s
            join stop_groups g on g.stop_id = s.stop_id
            where s.is_active = true
              and g.canonical_stop_id = s.stop_id
            order by s.stop_name, s.stop_id
            """, nativeQuery = true)
    List<Stop> findActiveCanonicalStops();

    /** All stop ids merged with the given one (including itself); empty when the stop does not exist. */
    @Query(value = """
            select m.stop_id
            from stop_groups g
            join stop_groups m on m.canonical_stop_id = g.canonical_stop_id
            where g.stop_id = :stopId
            order by m.stop_id
            """, nativeQuery = true)
    List<String> findGroupMemberIds(@Param("stopId") String stopId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Stop s set s.active = false where s.id not in :ids")
    int deactivateMissing(@Param("ids") Collection<String> ids);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Stop s set s.active = false")
    int deactivateAll();
}
