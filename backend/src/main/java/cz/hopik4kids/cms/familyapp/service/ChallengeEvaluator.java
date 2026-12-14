package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.ActivitySource;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeProgress;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.DailyActivity;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.domain.ProgressStatus;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeRepository;
import cz.hopik4kids.cms.familyapp.repository.DailyActivityRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Server-side challenge evaluation (docs/family-app.md §4.2). Recomputes a family's progress from its
 * stored daily totals; only challenges that already started and are still within their sync grace
 * period are touched, so data uploaded after the grace period never counts. Completion is final and
 * pays out once. Idempotent: running it again with the same data changes nothing.
 */
@Service
public class ChallengeEvaluator {

    private final ChallengeRepository challenges;
    private final ChallengeProgressRepository progress;
    private final DailyActivityRepository activity;
    private final PointsService points;

    public ChallengeEvaluator(ChallengeRepository challenges, ChallengeProgressRepository progress,
                              DailyActivityRepository activity, PointsService points) {
        this.challenges = challenges;
        this.progress = progress;
        this.activity = activity;
        this.points = points;
    }

    /** Caller must hold the family lock in the current transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void evaluateOpen(String familyId, Instant now) {
        LocalDate today = FamilyTime.today(now);
        for (Challenge c : challenges.findOpen(today, now)) {
            if (c.getGoalKind() != GoalKind.MANUAL) {
                evaluate(familyId, c, now);
            }
        }
    }

    private void evaluate(String familyId, Challenge c, Instant now) {
        ChallengeProgress p = progress.findByChallengeIdAndFamilyId(c.getId(), familyId).orElse(null);
        if (p != null && p.getStatus() != ProgressStatus.IN_PROGRESS) {
            return;
        }
        List<DailyActivity> days = activity.findByFamilyIdAndDateBetweenOrderByDateAsc(familyId, c.getStartsOn(), c.getEndsOn());
        if (days.isEmpty() && p == null) {
            return; // the family hasn't taken part yet
        }
        ToIntFunction<DailyActivity> metric = c.getType() == ChallengeType.DISTANCE
                ? DailyActivity::getDistanceMeters : DailyActivity::getSteps;

        if (p == null) {
            p = new ChallengeProgress();
            p.setChallengeId(c.getId());
            p.setFamilyId(familyId);
        }
        p.setSource(days.isEmpty() ? ActivitySource.MANUAL : days.get(days.size() - 1).getSource());
        if (c.getGoalKind() == GoalKind.TOTAL) {
            long sum = days.stream().mapToLong(metric::applyAsInt).sum();
            p.setCurrent((int) Math.min(Integer.MAX_VALUE, sum));
            p.setTarget(c.getTarget());
            p.setCompletedDays(null);
        } else {
            int hit = (int) days.stream().filter(d -> metric.applyAsInt(d) >= c.getDailyTarget()).count();
            p.setCurrent(hit);
            p.setTarget(c.getRequiredDays());
            p.setCompletedDays(hit);
        }
        boolean done = p.getCurrent() >= p.getTarget();
        if (done) {
            p.setStatus(ProgressStatus.COMPLETED);
            p.setCompletedAt(now);
        }
        progress.saveAndFlush(p);
        if (done) {
            points.awardChallenge(familyId, c, now);
        }
    }
}
