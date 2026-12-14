package cz.hopik4kids.cms.familyapp.push;

import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import cz.hopik4kids.cms.familyapp.service.FamilyTime;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;

/**
 * Daily (09:00 Prague): a physical reward whose pickup deadline is less than 2 days away gets one
 * "vyzvedněte si odměnu" push. {@code reminder_sent_at} makes it happen once.
 */
@Component
public class PickupReminderJob {

    static final Duration AHEAD = Duration.ofDays(2);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d. M.").withZone(FamilyTime.ZONE);

    private final RedemptionRepository redemptions;
    private final RewardRepository rewards;
    private final FamilyPushService push;

    public PickupReminderJob(RedemptionRepository redemptions, RewardRepository rewards, FamilyPushService push) {
        this.redemptions = redemptions;
        this.rewards = rewards;
        this.push = push;
    }

    @Scheduled(cron = "${app.family.push.pickup-reminder-cron:0 0 9 * * *}", zone = "Europe/Prague")
    public void run() {
        remind(Instant.now());
    }

    @Transactional
    public int remind(Instant now) {
        int n = 0;
        for (Redemption r : redemptions.findPickupsToRemind(now, now.plus(AHEAD))) {
            r.setReminderSentAt(now);
            redemptions.save(r);
            String title = rewards.findById(r.getRewardId()).map(x -> x.getTitle()).orElse("Odměna");
            push.notifyFamily(r.getFamilyId(), "Vyzvedněte si odměnu",
                    title + " na vás čeká na kroužku do " + DAY.format(r.getPickupDeadline()) + ".",
                    FamilyPushService.CHANNEL_REWARDS, "/rewards/redemptions");
            n++;
        }
        return n;
    }
}
