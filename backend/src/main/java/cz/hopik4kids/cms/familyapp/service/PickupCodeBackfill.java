package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Gives pickups created before V36 a short code on startup (encryption needs the app, not SQL). Idempotent. */
@Component
public class PickupCodeBackfill {

    private static final Logger log = LoggerFactory.getLogger(PickupCodeBackfill.class);

    private final RedemptionRepository redemptions;

    public PickupCodeBackfill(RedemptionRepository redemptions) {
        this.redemptions = redemptions;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void backfill() {
        int n = 0;
        for (Redemption r : redemptions.findByStatusAndPickupCodeHashIsNull(RedemptionStatus.PENDING_PICKUP)) {
            RewardService.assignPickupCode(r, redemptions);
            redemptions.saveAndFlush(r);
            n++;
        }
        if (n > 0) {
            log.info("Assigned pickup codes to {} pending pickups", n);
        }
    }
}
