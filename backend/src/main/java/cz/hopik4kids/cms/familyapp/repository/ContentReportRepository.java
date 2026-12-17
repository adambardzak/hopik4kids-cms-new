package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.ContentReport;
import cz.hopik4kids.cms.familyapp.domain.ReportStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

public interface ContentReportRepository extends JpaRepository<ContentReport, String> {

    List<ContentReport> findByStatusOrderByCreatedAtAsc(ReportStatus status);

    List<ContentReport> findAllByOrderByCreatedAtDesc();

    List<ContentReport> findByWorkoutIdOrderByCreatedAtDesc(String workoutId);

    long countByStatus(ReportStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ContentReport r where r.id = :id")
    Optional<ContentReport> lockById(@Param("id") String id);

    /** Reports filed by the household's parents (account deletion). */
    @Modifying
    @Query("delete from ContentReport r where r.reportedByParentId in"
            + " (select p.id from AppParent p where p.familyId = :familyId)")
    void deleteFiledByFamily(@Param("familyId") String familyId);

    @Modifying
    @Query("delete from ContentReport r where r.reportedByParentId = :parentId")
    void deleteFiledByParent(@Param("parentId") String parentId);
}
