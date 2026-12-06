package pl.pwr.transit.transit.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pl.pwr.transit.transit.entity.GtfsImport;

public interface GtfsImportRepository extends JpaRepository<GtfsImport, Long> {

    /** Id of the newest successful import, or null when none finished yet. */
    @Query(value = "select max(import_id) from gtfs_imports where status = 'success'", nativeQuery = true)
    Long findLatestSuccessfulImportId();
}
