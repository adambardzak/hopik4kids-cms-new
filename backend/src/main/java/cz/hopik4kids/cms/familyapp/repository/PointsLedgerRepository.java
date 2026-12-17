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

    List<PointsLedgerEntry> findByProfileIdOrderByCreatedAtDesc(String profileId);

    @Query("select coalesce(sum(e.delta), 0) from PointsLedgerEntry e where e.profileId = :profileId")
    long balance(@Param("profileId") String profileId);

    @Query("select coalesce(sum(e.delta), 0) from PointsLedgerEntry e where e.profileId = :profileId and e.reason in :reasons")
    long sumByReasons(@Param("profileId") String profileId, @Param("reasons") List<PointsReason> reasons);

    @Query("select coalesce(sum(e.delta), 0) from PointsLedgerEntry e where e.profileId = :profileId"
            + " and e.reason = :reason and e.createdAt >= :from and e.createdAt < :to")
    long sumBetween(@Param("profileId") String profileId, @Param("reason") PointsReason reason,
                    @Param("from") Instant from, @Param("to") Instant to);

    /** Admin "Domácnosti": all profiles of a household together. */
    @Query("select coalesce(sum(e.delta), 0) from PointsLedgerEntry e where e.profileId in"
            + " (select p.id from AppProfile p where p.familyId = :familyId)")
    long familyBalance(@Param("familyId") String familyId);

    boolean existsByChallengeIdAndProfileIdAndReason(String challengeId, String profileId, PointsReason reason);

    @Modifying
    @Query("delete from PointsLedgerEntry e where e.profileId = :profileId")
    void deleteAllByProfileId(@Param("profileId") String profileId);
}
