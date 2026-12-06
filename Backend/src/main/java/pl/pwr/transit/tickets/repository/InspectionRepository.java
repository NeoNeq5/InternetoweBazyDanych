package pl.pwr.transit.tickets.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.tickets.entity.Inspection;

import java.util.List;
import java.util.Optional;

public interface InspectionRepository extends JpaRepository<Inspection, Long> {

    @Query("""
            select i from Inspection i
            left join fetch i.ticket t
            left join fetch t.ticketType
            left join fetch t.user
            left join fetch i.route
            where i.inspector.id = :inspectorId
            order by i.inspectedAt desc, i.id desc
            """)
    List<Inspection> findByInspectorIdOrderByInspectedAtDesc(@Param("inspectorId") Long inspectorId);

    @Query("""
            select i from Inspection i
            left join fetch i.ticket t
            left join fetch t.ticketType
            left join fetch t.user
            left join fetch i.route
            where i.id = :inspectionId and i.inspector.id = :inspectorId
            """)
    Optional<Inspection> findByIdAndInspectorId(
            @Param("inspectionId") Long inspectionId,
            @Param("inspectorId") Long inspectorId
    );
}
