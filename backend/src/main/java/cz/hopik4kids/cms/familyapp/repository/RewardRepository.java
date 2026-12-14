package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.Reward;
import cz.hopik4kids.cms.familyapp.domain.RewardStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RewardRepository extends JpaRepository<Reward, String> {

    /** Published and not past {@code availableUntil}; sold-out rewards included (the app shows them). */
    @Query("select r from Reward r where r.status = cz.hopik4kids.cms.familyapp.domain.RewardStatus.PUBLISHED"
            + " and (r.availableUntil is null or r.availableUntil > :now) order by r.pricePoints, r.title")
    List<Reward> findAvailable(@Param("now") Instant now);

    /** Row lock: redeeming, expiry refunds and stock edits of one reward run one after another. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reward r where r.id = :id")
    Optional<Reward> lockById(@Param("id") String id);

    List<Reward> findByStatusOrderByCreatedAtDesc(RewardStatus status);

    List<Reward> findAllByOrderByCreatedAtDesc();

    boolean existsBySponsorId(String sponsorId);
}
