package pl.pwr.transit.transit.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.transit.entity.StopTime;
import pl.pwr.transit.transit.entity.StopTimeId;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface StopTimeRepository extends JpaRepository<StopTime, StopTimeId> {

    /**
     * Departures across GTFS service days in [fromDate, toDate], strictly after the
     * (service_date + departure_time, trip_id) cursor, ascending.
     * Pass routeId = "" for all routes and directionId &lt; 0 for both directions;
     * cursorAt is a local timestamp literal ("yyyy-MM-dd HH:mm:ss").
     */
    @Query(value = """
            select sd.service_date,
                   st.departure_time,
                   t.trip_headsign,
                   t.trip_id,
                   r.route_id,
                   r.short_name,
                   r.vehicle_type_code,
                   t.direction_id
            from stop_times st
            join trips t on t.trip_id = st.trip_id
            join routes r on r.route_id = t.route_id
            join service_dates sd on sd.service_id = t.service_id
            where st.stop_id in (:stopIds)
              and ((:routeId = '' and r.is_active = true) or t.route_id = :routeId)
              and (:directionId < 0 or t.direction_id = :directionId)
              and sd.service_date between :fromDate and :toDate
              and (sd.service_date + st.departure_time, st.trip_id)
                  > (cast(:cursorAt as timestamp), cast(:cursorTripId as text))
            order by sd.service_date + st.departure_time, st.trip_id
            limit :limit
            """, nativeQuery = true)
    List<Object[]> findDeparturesAfter(
            @Param("stopIds") Collection<String> stopIds,
            @Param("routeId") String routeId,
            @Param("directionId") short directionId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("cursorAt") String cursorAt,
            @Param("cursorTripId") String cursorTripId,
            @Param("limit") int limit
    );

    /**
     * Same as {@link #findDeparturesAfter} but strictly before the cursor, descending (closest first).
     */
    @Query(value = """
            select sd.service_date,
                   st.departure_time,
                   t.trip_headsign,
                   t.trip_id,
                   r.route_id,
                   r.short_name,
                   r.vehicle_type_code,
                   t.direction_id
            from stop_times st
            join trips t on t.trip_id = st.trip_id
            join routes r on r.route_id = t.route_id
            join service_dates sd on sd.service_id = t.service_id
            where st.stop_id in (:stopIds)
              and ((:routeId = '' and r.is_active = true) or t.route_id = :routeId)
              and (:directionId < 0 or t.direction_id = :directionId)
              and sd.service_date between :fromDate and :toDate
              and (sd.service_date + st.departure_time, st.trip_id)
                  < (cast(:cursorAt as timestamp), cast(:cursorTripId as text))
            order by sd.service_date + st.departure_time desc, st.trip_id desc
            limit :limit
            """, nativeQuery = true)
    List<Object[]> findDeparturesBefore(
            @Param("stopIds") Collection<String> stopIds,
            @Param("routeId") String routeId,
            @Param("directionId") short directionId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("cursorAt") String cursorAt,
            @Param("cursorTripId") String cursorTripId,
            @Param("limit") int limit
    );

    @Query(value = """
            select st.stop_sequence,
                   g.canonical_stop_id,
                   s.stop_name,
                   s.stop_lat,
                   s.stop_lon,
                   coalesce(st.arrival_time, st.departure_time) as arrival_time,
                   coalesce(st.departure_time, st.arrival_time) as departure_time
            from stop_times st
            join stops s on s.stop_id = st.stop_id
            join stop_groups g on g.stop_id = st.stop_id
            where st.trip_id = :tripId
            order by st.stop_sequence
            """, nativeQuery = true)
    List<Object[]> findStopsForTrip(@Param("tripId") String tripId);
}
