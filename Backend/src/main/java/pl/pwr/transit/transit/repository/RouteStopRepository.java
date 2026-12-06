package pl.pwr.transit.transit.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.transit.entity.RouteStop;
import pl.pwr.transit.transit.entity.RouteStopId;
import pl.pwr.transit.transit.entity.Stop;

import java.util.Collection;
import java.util.List;

public interface RouteStopRepository extends JpaRepository<RouteStop, RouteStopId> {

    List<RouteStop> findByStopIdInOrderByRouteIdAscDirectionIdAsc(Collection<String> stopIds);

    /** Stops of a route direction in travel order, each replaced by its group's canonical stop. */
    @Query(value = """
            select c.*
            from route_stops rs
            join stop_groups g on g.stop_id = rs.stop_id
            join stops c on c.stop_id = g.canonical_stop_id
            where rs.route_id = :routeId
              and rs.direction_id = :directionId
              and c.is_active = true
            order by rs.stop_sequence asc, c.stop_name asc
            """, nativeQuery = true)
    List<Stop> findStopsByRouteAndDirection(
            @Param("routeId") String routeId,
            @Param("directionId") short directionId
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from RouteStop rs")
    int deleteAllLinks();
}
