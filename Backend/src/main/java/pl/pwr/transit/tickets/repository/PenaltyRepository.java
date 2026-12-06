package pl.pwr.transit.tickets.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.pwr.transit.tickets.entity.Penalty;

import java.util.List;
import java.util.Optional;

public interface PenaltyRepository extends JpaRepository<Penalty, Long> {

    @Query("""
            select p from Penalty p
            join fetch p.inspection
            where p.user.id = :userId
            order by p.issuedAt desc, p.id desc
            """)
    List<Penalty> findByUserIdOrderByIssuedAtDesc(@Param("userId") Long userId);

    @Query("""
            select p from Penalty p
            join fetch p.inspection
            where p.id = :penaltyId and p.user.id = :userId
            """)
    Optional<Penalty> findByIdAndUserId(@Param("penaltyId") Long penaltyId, @Param("userId") Long userId);
    @Query("""
            select p from Penalty p
            join fetch p.inspection i
            left join fetch p.user
            where i.inspector.id = :inspectorId
            order by p.issuedAt desc, p.id desc
            """)
    List<Penalty> findByInspectorIdOrderByIssuedAtDesc(@Param("inspectorId") Long inspectorId);

    @Query("""
            select p from Penalty p
            join fetch p.inspection i
            left join fetch p.user
            where p.id = :penaltyId and i.inspector.id = :inspectorId
            """)
    Optional<Penalty> findByIdAndInspectorId(@Param("penaltyId") Long penaltyId, @Param("inspectorId") Long inspectorId);

    @Query("select p.inspection.id from Penalty p where p.inspection.inspector.id = :inspectorId")
    List<Long> findInspectionIdsWithPenaltyByInspectorId(@Param("inspectorId") Long inspectorId);

    boolean existsByInspectionId(Long inspectionId);

    boolean existsByPenaltyNumber(String penaltyNumber);
}
