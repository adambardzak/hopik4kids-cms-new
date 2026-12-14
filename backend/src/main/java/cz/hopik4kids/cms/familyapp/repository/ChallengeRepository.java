package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface ChallengeRepository extends JpaRepository<Challenge, String> {

    /** Published challenges running on {@code day}. */
    @Query("select c from Challenge c where c.status = cz.hopik4kids.cms.familyapp.domain.ChallengeStatus.PUBLISHED"
            + " and c.startsOn <= :day and c.endsOn >= :day order by c.endsOn, c.title")
    List<Challenge> findActiveOn(@Param("day") LocalDate day);

    /** Published challenges that already started and still accept data at {@code now}. */
    @Query("select c from Challenge c where c.status = cz.hopik4kids.cms.familyapp.domain.ChallengeStatus.PUBLISHED"
            + " and c.startsOn <= :today and c.syncGraceUntil >= :now")
    List<Challenge> findOpen(@Param("today") LocalDate today, @Param("now") Instant now);

    List<Challenge> findByStatusOrderByStartsOnDesc(ChallengeStatus status);

    List<Challenge> findAllByOrderByStartsOnDesc();

    boolean existsBySponsorId(String sponsorId);
}
