package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.Challenge;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

/** Mobile {@code Challenge}. */
public record ChallengeDto(String id, String type, String title, String description, GoalDto goal,
                           LocalDate startsOn, LocalDate endsOn, Instant syncGraceUntil, int points,
                           String sponsorId) {

    public static ChallengeDto from(Challenge c) {
        return new ChallengeDto(c.getId(), c.getType().name().toLowerCase(Locale.ROOT), c.getTitle(),
                c.getDescription(), GoalDto.from(c), c.getStartsOn(), c.getEndsOn(), c.getSyncGraceUntil(),
                c.getPoints(), c.getSponsorId());
    }
}
