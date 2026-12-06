package pl.pwr.transit.transit.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.transit.entity.Trip;

import java.util.List;

public interface TripRepository extends JpaRepository<Trip, String> {

    /**
     * Rows of (route_id, direction_id, trip_headsign): the most common headsign per route direction.
     * Pass routeId = "" for all routes.
     */
    @Query(value = """
            select route_id, direction_id, trip_headsign
            from (select t.route_id,
                         t.direction_id,
                         t.trip_headsign,
                         row_number() over (
                             partition by t.route_id, t.direction_id
                             order by count(*) desc, t.trip_headsign
                         ) as rank
                  from trips t
                  where t.is_active = true
                    and (:routeId = '' or t.route_id = :routeId)
                    and coalesce(t.trip_headsign, '') <> ''
                  group by t.route_id, t.direction_id, t.trip_headsign) ranked
            where rank = 1
            """, nativeQuery = true)
    List<Object[]> findMainHeadsigns(@Param("routeId") String routeId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from Trip t")
    int deleteAllTrips();
}
