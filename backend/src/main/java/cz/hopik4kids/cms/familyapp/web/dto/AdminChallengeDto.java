package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.Challenge;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/** Admin view of a challenge, goal fields flattened for the form, plus participation stats (profiles since v2). */
public record AdminChallengeDto(String id, String type, String title, String description, String goalKind,
                                Integer target, Integer dailyTarget, Integer requiredDays,
                                LocalDate startsOn, LocalDate endsOn, Instant syncGraceUntil, int points,
                                String sponsorId, String status, Instant publishedAt, Instant createdAt,
                                long joinedFamilies, long completedFamilies, List<String> audiences,
                                List<String> workoutTypes) {

    public static AdminChallengeDto from(Challenge c, long joined, long completed) {
        return new AdminChallengeDto(c.getId(), c.getType().name().toLowerCase(Locale.ROOT), c.getTitle(),
                c.getDescription(), c.getGoalKind().name().toLowerCase(Locale.ROOT), c.getTarget(),
                c.getDailyTarget(), c.getRequiredDays(), c.getStartsOn(), c.getEndsOn(), c.getSyncGraceUntil(),
                c.getPoints(), c.getSponsorId(), c.getStatus().name().toLowerCase(Locale.ROOT), c.getPublishedAt(),
                c.getCreatedAt(), joined, completed, ChallengeDto.audiences(c), ChallengeDto.workoutTypes(c));
    }
}
