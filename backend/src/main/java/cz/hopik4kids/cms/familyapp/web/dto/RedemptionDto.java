package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;

/** Mobile {@code Redemption}. */
public record RedemptionDto(String id, String rewardId, String familyId, String status, int pointsSpent,
                            Instant createdAt, String code, String pickupToken, Instant pickupDeadline) {
}
