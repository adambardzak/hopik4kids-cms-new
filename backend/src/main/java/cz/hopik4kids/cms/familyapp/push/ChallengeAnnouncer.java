package cz.hopik4kids.cms.familyapp.push;

import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.repository.ChallengeRepository;
import cz.hopik4kids.cms.familyapp.service.FamilyTime;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;

/**
 * "Nová výzva" push (docs/family-app.md §7): on publish when the challenge already started, otherwise
 * by the 08:00 (Prague) job on its start date. {@code announced_at} makes it happen once.
 */
@Component
public class ChallengeAnnouncer {

    private final ChallengeRepository challenges;
    private final FamilyPushService push;

    public ChallengeAnnouncer(ChallengeRepository challenges, FamilyPushService push) {
        this.challenges = challenges;
        this.push = push;
    }

    /** Called when publishing; announces now if the challenge has started. Caller saves the challenge. */
    public void onPublish(Challenge c, Instant now) {
        if (!c.getStartsOn().isAfter(FamilyTime.today(now))) {
            announce(c, now);
        }
    }

    @Scheduled(cron = "${app.family.push.announce-cron:0 0 8 * * *}", zone = "Europe/Prague")
    public void morning() {
        announceDue(Instant.now());
    }

    /** Published, running today and not announced yet. Idempotent. */
    @Transactional
    public int announceDue(Instant now) {
        LocalDate today = FamilyTime.today(now);
        int n = 0;
        for (Challenge c : challenges.findActiveOn(today)) {
            if (c.getAnnouncedAt() == null) {
                announce(c, now);
                challenges.save(c);
                n++;
            }
        }
        return n;
    }

    private void announce(Challenge c, Instant now) {
        c.setAnnouncedAt(now);
        push.notifyAllFamilies("Nová výzva: " + c.getTitle(),
                "Podívejte se, co vás čeká, a pusťte se do toho spolu.",
                FamilyPushService.CHANNEL_CHALLENGES, "/challenges/" + c.getId());
    }
}
