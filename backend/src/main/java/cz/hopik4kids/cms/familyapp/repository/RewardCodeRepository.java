package cz.hopik4kids.cms.familyapp.repository;

import cz.hopik4kids.cms.familyapp.domain.RewardCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RewardCodeRepository extends JpaRepository<RewardCode, String> {

    /** Oldest free code; the caller holds the reward lock, so no two redeems take the same one. */
    Optional<RewardCode> findFirstByRewardIdAndRedemptionIdIsNullOrderByCreatedAtAsc(String rewardId);

    long countByRewardIdAndRedemptionIdIsNull(String rewardId);

    long countByRewardIdAndRedemptionIdIsNotNull(String rewardId);

    List<RewardCode> findByRewardIdAndCodeIn(String rewardId, Collection<String> codes);
}
