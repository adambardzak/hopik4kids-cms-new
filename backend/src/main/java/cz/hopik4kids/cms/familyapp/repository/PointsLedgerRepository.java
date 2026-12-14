package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface PointsLedgerRepository extends JpaRepository<PointsLedgerEntry, String> {

    List<PointsLedgerEntry> findByFamilyIdOrderByCreatedAtDesc(String familyId);

    @Query("select coalesce(sum(e.delta), 0) from PointsLedgerEntry e where e.familyId = :familyId")
    long balance(@Param("familyId") String familyId);

    @Query("select coalesce(sum(e.delta), 0) from PointsLedgerEntry e where e.familyId = :familyId and e.reason in :reasons")
    long sumByReasons(@Param("familyId") String familyId, @Param("reasons") List<PointsReason> reasons);

    @Query("select coalesce(sum(e.delta), 0) from PointsLedgerEntry e where e.familyId = :familyId"
            + " and e.reason = :reason and e.createdAt >= :from and e.createdAt < :to")
    long sumBetween(@Param("familyId") String familyId, @Param("reason") PointsReason reason,
                    @Param("from") Instant from, @Param("to") Instant to);

    boolean existsByChallengeIdAndFamilyIdAndReason(String challengeId, String familyId, PointsReason reason);

    @Modifying
    @Query("delete from PointsLedgerEntry e where e.familyId = :familyId")
    void deleteAllByFamilyId(@Param("familyId") String familyId);
}
