package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;

/** Mobile {@code ChallengeProgress}. */
public record ChallengeProgressDto(String challengeId, String familyId, String source, int current, int target,
                                   Integer completedDays, String status, Instant completedAt) {
}
