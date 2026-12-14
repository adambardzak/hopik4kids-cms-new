package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/** Nightly (docs/family-app.md §4.2): unfinished progress after a challenge's grace period → failed. */
@Component
public class ChallengeFailJob {

    private static final Logger log = LoggerFactory.getLogger(ChallengeFailJob.class);

    private final ChallengeProgressRepository progress;

    public ChallengeFailJob(ChallengeProgressRepository progress) {
        this.progress = progress;
    }

    @Scheduled(cron = "${app.family.fail-job-cron:0 30 2 * * *}", zone = "Europe/Prague")
    public void run() {
        failExpired(Instant.now());
    }

    /** Idempotent: completed and already failed rows are never touched. */
    @Transactional
    public int failExpired(Instant now) {
        int n = progress.failExpired(now);
        if (n > 0) {
            log.info("Marked {} challenge progress rows as failed", n);
        }
        return n;
    }
}
