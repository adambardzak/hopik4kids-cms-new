package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.ChallengeProgress;
import cz.hopik4kids.cms.familyapp.domain.ProgressStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ChallengeProgressRepository extends JpaRepository<ChallengeProgress, String> {

    Optional<ChallengeProgress> findByChallengeIdAndProfileId(String challengeId, String profileId);

    List<ChallengeProgress> findByProfileIdOrderByCreatedAtDesc(String profileId);

    long countByProfileIdAndStatus(String profileId, ProgressStatus status);

    List<ChallengeProgress> findByProfileIdAndStatus(String profileId, ProgressStatus status);

    long countByChallengeId(String challengeId);

    long countByChallengeIdAndStatus(String challengeId, ProgressStatus status);

    /** Nightly: unfinished progress of challenges whose grace period is over becomes FAILED. Idempotent. */
    @Modifying
    @Query("update ChallengeProgress p set p.status = cz.hopik4kids.cms.familyapp.domain.ProgressStatus.FAILED,"
            + " p.updatedAt = :now"
            + " where p.status = cz.hopik4kids.cms.familyapp.domain.ProgressStatus.IN_PROGRESS"
            + " and p.challengeId in (select c.id from Challenge c where c.syncGraceUntil < :now)")
    int failExpired(@Param("now") Instant now);

    /** Archiving a challenge ends it: unfinished progress fails, completed stays. */
    @Modifying
    @Query("update ChallengeProgress p set p.status = cz.hopik4kids.cms.familyapp.domain.ProgressStatus.FAILED,"
            + " p.updatedAt = :now where p.challengeId = :challengeId"
            + " and p.status = cz.hopik4kids.cms.familyapp.domain.ProgressStatus.IN_PROGRESS")
    int failUnfinished(@Param("challengeId") String challengeId, @Param("now") Instant now);

    @Modifying
    @Query("delete from ChallengeProgress p where p.profileId = :profileId")
    void deleteAllByProfileId(@Param("profileId") String profileId);
}
