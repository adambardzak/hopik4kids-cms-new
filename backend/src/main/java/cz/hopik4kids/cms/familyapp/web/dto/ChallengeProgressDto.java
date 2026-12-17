package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;

/** Mobile {@code ChallengeProgress}; per profile since v2 (docs/app-v2.md §4). */
public record ChallengeProgressDto(String challengeId, String profileId, String source, int current, int target,
                                   Integer completedDays, String status, Instant completedAt) {
}
