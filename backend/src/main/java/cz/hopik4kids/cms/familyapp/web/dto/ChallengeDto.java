package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.WorkoutType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Mobile {@code Challenge}. v2: {@code audiences} (adult|kindergarten|school) and {@code workoutTypes}
 * (null = every type) for {@code workout_*} challenges.
 */
public record ChallengeDto(String id, String type, String title, String description, GoalDto goal,
                           LocalDate startsOn, LocalDate endsOn, Instant syncGraceUntil, int points,
                           String sponsorId, List<String> audiences, List<String> workoutTypes) {

    public static ChallengeDto from(Challenge c) {
        return new ChallengeDto(c.getId(), c.getType().name().toLowerCase(Locale.ROOT), c.getTitle(),
                c.getDescription(), GoalDto.from(c), c.getStartsOn(), c.getEndsOn(), c.getSyncGraceUntil(),
                c.getPoints(), c.getSponsorId(), audiences(c), workoutTypes(c));
    }

    public static List<String> audiences(Challenge c) {
        return c.getAudiences() == null ? List.of() : c.getAudiences().stream().sorted().map(ProfileKind::api).toList();
    }

    public static List<String> workoutTypes(Challenge c) {
        return c.getWorkoutTypes() == null || c.getWorkoutTypes().isEmpty() ? null
                : c.getWorkoutTypes().stream().sorted().map(WorkoutType::api).toList();
    }
}
