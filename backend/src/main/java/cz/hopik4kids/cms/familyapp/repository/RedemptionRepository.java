package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RedemptionRepository extends JpaRepository<Redemption, String> {

    List<Redemption> findByFamilyIdOrderByCreatedAtDesc(String familyId);

    Optional<Redemption> findByPickupTokenHash(String pickupTokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Redemption r where r.id = :id")
    Optional<Redemption> lockById(@Param("id") String id);

    @Query("select r.id from Redemption r where r.status = cz.hopik4kids.cms.familyapp.domain.RedemptionStatus.PENDING_PICKUP"
            + " and r.pickupDeadline < :now")
    List<String> findExpiredPickupIds(@Param("now") Instant now);

    /** Pending pickups of existing families, due within the window, not reminded yet. */
    @Query("select r from Redemption r where r.status = cz.hopik4kids.cms.familyapp.domain.RedemptionStatus.PENDING_PICKUP"
            + " and r.familyId is not null and r.reminderSentAt is null"
            + " and r.pickupDeadline > :now and r.pickupDeadline <= :until")
    List<Redemption> findPickupsToRemind(@Param("now") Instant now, @Param("until") Instant until);

    long countByStatus(RedemptionStatus status);

    List<Redemption> findTop500ByStatusOrderByCreatedAtDesc(RedemptionStatus status);

    List<Redemption> findTop500ByOrderByCreatedAtDesc();

    long countByRewardId(String rewardId);
}
