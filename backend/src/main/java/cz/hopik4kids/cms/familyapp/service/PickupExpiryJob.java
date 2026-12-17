package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;

/**
 * Nightly (docs/family-app.md §4.5): a physical reward not picked up by its deadline expires, the
 * points come back ({@code redemption_refund}) and the item returns to stock. Each redemption is
 * handled in its own transaction under its row lock and re-checked, so the job is idempotent; the
 * unique index on refunds is the backstop.
 */
@Component
public class PickupExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(PickupExpiryJob.class);

    private final RedemptionRepository redemptions;
    private final RewardRepository rewards;
    private final PointsLedgerRepository ledger;
    private final TransactionTemplate tx;

    public PickupExpiryJob(RedemptionRepository redemptions, RewardRepository rewards, PointsLedgerRepository ledger,
                           PlatformTransactionManager txManager) {
        this.redemptions = redemptions;
        this.rewards = rewards;
        this.ledger = ledger;
        this.tx = new TransactionTemplate(txManager);
    }

    @Scheduled(cron = "${app.family.pickup-expiry-cron:0 45 2 * * *}", zone = "Europe/Prague")
    public void run() {
        expire(Instant.now());
    }

    public int expire(Instant now) {
        int n = 0;
        for (String id : redemptions.findExpiredPickupIds(now)) {
            Boolean done = tx.execute(status -> expireOne(id, now));
            if (Boolean.TRUE.equals(done)) {
                n++;
            }
        }
        if (n > 0) {
            log.info("Expired {} unclaimed reward pickups", n);
        }
        return n;
    }

    private boolean expireOne(String id, Instant now) {
        Redemption r = redemptions.lockById(id).orElse(null);
        if (r == null || r.getStatus() != RedemptionStatus.PENDING_PICKUP || !r.getPickupDeadline().isBefore(now)) {
            return false;
        }
        r.setStatus(RedemptionStatus.EXPIRED);
        redemptions.save(r);
        rewards.lockById(r.getRewardId()).ifPresent(reward -> {
            if (reward.getStockLeft() != null) {
                reward.setStockLeft(reward.getStockLeft() + 1);
                rewards.save(reward);
            }
        });
        // Back to the profile that paid; a deleted profile (or household) has no ledger to refund to.
        if (r.getProfileId() != null) {
            PointsLedgerEntry e = new PointsLedgerEntry();
            e.setProfileId(r.getProfileId());
            e.setDelta(r.getPointsSpent());
            e.setReason(PointsReason.REDEMPTION_REFUND);
            e.setRedemptionId(r.getId());
            e.setNote("Odměna nebyla vyzvednuta včas");
            ledger.save(e);
        }
        return true;
    }
}
