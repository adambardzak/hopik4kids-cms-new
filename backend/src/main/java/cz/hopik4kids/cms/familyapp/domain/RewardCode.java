package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One discount code of a {@code code} reward; free while {@code redemptionId} is null. */
@Entity
@Table(name = "reward_code")
public class RewardCode extends BaseEntity {

    @Column(name = "reward_id", nullable = false)
    private String rewardId;

    @Column(nullable = false, length = 100)
    private String code;

    @Column(name = "redemption_id")
    private String redemptionId;

    public String getRewardId() {
        return rewardId;
    }

    public void setRewardId(String rewardId) {
        this.rewardId = rewardId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getRedemptionId() {
        return redemptionId;
    }

    public void setRedemptionId(String redemptionId) {
        this.redemptionId = redemptionId;
    }
}
