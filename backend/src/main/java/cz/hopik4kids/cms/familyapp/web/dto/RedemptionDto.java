package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;

/**
 * Mobile {@code Redemption}. {@code pickupCode} ({@code XXXX-XXXX}) is shown under the QR for typing in;
 * like {@code pickupToken} it is only set while the pickup is pending. {@code profileId}: whose points paid (v2).
 */
public record RedemptionDto(String id, String rewardId, String familyId, String profileId, String status, int pointsSpent,
                            Instant createdAt, String code, String pickupToken, Instant pickupDeadline,
                            String pickupCode) {
}
