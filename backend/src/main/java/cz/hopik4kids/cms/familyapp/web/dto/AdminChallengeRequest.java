package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Create/update of a draft challenge. {@code target} for goalKind {@code total};
 * {@code dailyTarget} + {@code requiredDays} for {@code daily}; neither for {@code manual}.
 * {@code syncGraceUntil} defaults to noon (Prague) of the day after {@code endsOn}.
 */
public record AdminChallengeRequest(String type, String title, String description, String goalKind,
                                    Integer target, Integer dailyTarget, Integer requiredDays,
                                    LocalDate startsOn, LocalDate endsOn, Instant syncGraceUntil, Integer points) {
}
