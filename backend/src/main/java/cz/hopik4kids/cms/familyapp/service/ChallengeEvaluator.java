package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.ActivitySource;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeProgress;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.DailyActivity;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.ProgressStatus;
import cz.hopik4kids.cms.familyapp.domain.Workout;
import cz.hopik4kids.cms.familyapp.domain.WorkoutSource;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeRepository;
import cz.hopik4kids.cms.familyapp.repository.DailyActivityRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Server-side challenge evaluation per profile (docs/family-app.md §4.2, docs/app-v2.md §3.3). Recomputes a
 * profile's progress from stored data; only challenges for the profile's kind (audience) that already started
 * and are still within their sync grace period are touched, so data uploaded after the grace period never
 * counts. Sources:
 * <ul>
 * <li>{@code steps}/{@code distance}: the daily totals sent by the phone of the parent whose adult profile it is
 * (children have no phone, these never move for them),</li>
 * <li>{@code workout_count}/{@code workout_minutes}/{@code workout_distance}: workouts the profile took part in,
 * by the Prague day they started, optionally only some types.</li>
 * </ul>
 * Completion is final and pays out once (points + {@link XpService#PER_CHALLENGE} XP); progress still running
 * is recomputed downwards too, e.g. after a workout was deleted. Idempotent.
 */
@Service
public class ChallengeEvaluator {

    private final ChallengeRepository challenges;
    private final ChallengeProgressRepository progress;
    private final DailyActivityRepository activity;
    private final WorkoutRepository workouts;
    private final PointsService points;
    private final XpService xp;

    public ChallengeEvaluator(ChallengeRepository challenges, ChallengeProgressRepository progress,
                              DailyActivityRepository activity, WorkoutRepository workouts, PointsService points,
                              XpService xp) {
        this.challenges = challenges;
        this.progress = progress;
        this.activity = activity;
        this.workouts = workouts;
        this.points = points;
        this.xp = xp;
    }

    /** Caller must hold the household lock in the current transaction. Returns true if something completed. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean evaluateOpen(AppProfile profile, Instant now) {
        LocalDate today = FamilyTime.today(now);
        boolean completed = false;
        for (Challenge c : challenges.findOpen(today, now)) {
            if (c.getGoalKind() != GoalKind.MANUAL && c.getAudiences() != null && c.getAudiences().contains(profile.getKind())) {
                completed |= evaluate(profile, c, now);
            }
        }
        if (completed) {
            xp.recompute(profile.getId());
        }
        return completed;
    }

    private boolean evaluate(AppProfile profile, Challenge c, Instant now) {
        ChallengeProgress p = progress.findByChallengeIdAndProfileId(c.getId(), profile.getId()).orElse(null);
        if (p != null && p.getStatus() != ProgressStatus.IN_PROGRESS) {
            return false;
        }
        Days days = c.getType().isWorkout() ? fromWorkouts(profile, c) : fromDailyActivity(profile, c);
        if (days == null || (days.values.isEmpty() && p == null)) {
            return false; // the profile hasn't taken part yet
        }
        if (p == null) {
            p = new ChallengeProgress();
            p.setChallengeId(c.getId());
            p.setProfileId(profile.getId());
        }
        p.setSource(days.source);
        if (c.getGoalKind() == GoalKind.TOTAL) {
            long sum = days.values.values().stream().mapToLong(Long::longValue).sum();
            p.setCurrent((int) Math.min(Integer.MAX_VALUE, sum));
            p.setTarget(c.getTarget());
            p.setCompletedDays(null);
        } else {
            int hit = (int) days.values.values().stream().filter(v -> v >= c.getDailyTarget()).count();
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
            points.awardChallenge(profile.getId(), c, now);
        }
        return done;
    }

    /** Value per Prague day and the source of the latest data. */
    private record Days(Map<LocalDate, Long> values, ActivitySource source) {
    }

    /** Only an adult profile has a phone; null = this challenge can't move for the profile. */
    private Days fromDailyActivity(AppProfile profile, Challenge c) {
        if (profile.getKind() != ProfileKind.ADULT || profile.getParentId() == null) {
            return null;
        }
        List<DailyActivity> rows = activity.findByParentIdAndDateBetweenOrderByDateAsc(profile.getParentId(),
                c.getStartsOn(), c.getEndsOn());
        Map<LocalDate, Long> values = new TreeMap<>();
        for (DailyActivity d : rows) {
            values.put(d.getDate(), (long) (c.getType() == ChallengeType.DISTANCE ? d.getDistanceMeters() : d.getSteps()));
        }
        return new Days(values, rows.isEmpty() ? ActivitySource.MANUAL : rows.get(rows.size() - 1).getSource());
    }

    private Days fromWorkouts(AppProfile profile, Challenge c) {
        List<Workout> list = workouts.findOfProfileBetween(profile.getId(), FamilyTime.startOf(c.getStartsOn()),
                FamilyTime.startOf(c.getEndsOn().plusDays(1)));
        Map<LocalDate, Long> values = new TreeMap<>();
        Workout last = null;
        for (Workout w : list) {
            if (c.getWorkoutTypes() != null && !c.getWorkoutTypes().isEmpty() && !c.getWorkoutTypes().contains(w.getType())) {
                continue;
            }
            long v = switch (c.getType()) {
                case WORKOUT_COUNT -> 1;
                case WORKOUT_MINUTES -> (w.getMovingSec() != null ? w.getMovingSec() : w.getDurationSec()) / 60;
                case WORKOUT_DISTANCE -> w.getDistanceM() == null ? 0 : w.getDistanceM();
                default -> 0;
            };
            values.merge(FamilyTime.today(w.getStartedAt()), v, Long::sum);
            last = w;
        }
        return new Days(values, last == null ? ActivitySource.MANUAL : source(last.getSource()));
    }

    /** The app's {@code DataSource} knows healthkit|health_connect|manual; recorded in the app = manual. */
    private static ActivitySource source(WorkoutSource s) {
        return switch (s) {
            case HEALTHKIT -> ActivitySource.HEALTHKIT;
            case HEALTH_CONNECT -> ActivitySource.HEALTH_CONNECT;
            case APP -> ActivitySource.MANUAL;
        };
    }
}
