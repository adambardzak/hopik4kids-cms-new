package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ProgressStatus;
import cz.hopik4kids.cms.familyapp.domain.Workout;
import cz.hopik4kids.cms.familyapp.domain.WorkoutParticipant;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutParticipantRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * XP and levels (docs/app-v2.md §3.1). A workout gives each participant 1 XP per minute of movement
 * ({@code movingSec}, else {@code durationSec}), at most {@value #MAX_PER_WORKOUT}; a profile gets at most
 * {@value #MAX_PER_DAY} workout XP per Prague day (the day the workout started). A completed challenge adds
 * {@value #PER_CHALLENGE} XP (outside the daily cap). Everything is recomputed from the source rows, so
 * importing, deleting or re-running never drifts: {@link #reallocateDay} hands out a day's cap to the
 * day's workouts in start order, {@link #recompute} sums XP into the profile and derives the level.
 * Callers hold the household lock.
 */
@Service
public class XpService {

    public static final int MAX_PER_WORKOUT = 120;
    public static final int MAX_PER_DAY = 240;
    public static final int PER_CHALLENGE = 50;
    static final int XP_PER_LEVEL_STEP = 50;

    private final AppProfileRepository profiles;
    private final WorkoutRepository workouts;
    private final WorkoutParticipantRepository participants;
    private final ChallengeProgressRepository progress;

    public XpService(AppProfileRepository profiles, WorkoutRepository workouts,
                     WorkoutParticipantRepository participants, ChallengeProgressRepository progress) {
        this.profiles = profiles;
        this.workouts = workouts;
        this.participants = participants;
        this.progress = progress;
    }

    /** {@code floor(sqrt(xp / 50)) + 1}: L2 = 50 XP, L3 = 200, L5 = 800, L10 = 4 050. */
    public static int level(long xp) {
        return (int) Math.floor(Math.sqrt(Math.max(0, xp) / (double) XP_PER_LEVEL_STEP)) + 1;
    }

    /** XP at which the level after {@code level} starts. */
    public static int nextLevelXp(int level) {
        return XP_PER_LEVEL_STEP * level * level;
    }

    /** XP one workout is worth before the daily cap. */
    public static int workoutXp(Workout w) {
        Integer sec = w.getMovingSec() != null ? w.getMovingSec() : Integer.valueOf(w.getDurationSec());
        return Math.max(0, Math.min(MAX_PER_WORKOUT, sec / 60));
    }

    /** Re-distributes the profile's daily cap over its (not deleted) workouts of that Prague day. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reallocateDay(String profileId, LocalDate day) {
        List<Workout> list = workouts.findOfProfileBetween(profileId, FamilyTime.startOf(day),
                FamilyTime.startOf(day.plusDays(1)));
        if (list.isEmpty()) {
            return;
        }
        Map<String, WorkoutParticipant> rows = participants.findByWorkoutIdIn(list.stream().map(Workout::getId).toList())
                .stream().filter(p -> p.getProfileId().equals(profileId))
                .collect(Collectors.toMap(WorkoutParticipant::getWorkoutId, p -> p, (a, b) -> a, HashMap::new));
        int used = 0;
        for (Workout w : list) {
            WorkoutParticipant p = rows.get(w.getId());
            if (p == null) {
                continue;
            }
            int xp = Math.min(workoutXp(w), MAX_PER_DAY - used);
            used += xp;
            if (p.getXpAwarded() != xp) {
                p.setXpAwarded(xp);
                participants.save(p);
            }
        }
        participants.flush();
    }

    /** Workout XP + 50 per completed challenge → profile {@code xp} and {@code level}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public AppProfile recompute(String profileId) {
        AppProfile p = profiles.findById(profileId).orElse(null);
        if (p == null) {
            return null;
        }
        long xp = participants.sumXp(profileId)
                + (long) PER_CHALLENGE * progress.countByProfileIdAndStatus(profileId, ProgressStatus.COMPLETED);
        int value = (int) Math.min(Integer.MAX_VALUE, xp);
        if (p.getXp() != value || p.getLevel() != level(value)) {
            p.setXp(value);
            p.setLevel(level(value));
            p = profiles.saveAndFlush(p);
        }
        return p;
    }
}
