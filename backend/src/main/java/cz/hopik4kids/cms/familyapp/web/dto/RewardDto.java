package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;

/** Mobile {@code Reward}. {@code stockLeft} null = unlimited, 0 = sold out. */
public record RewardDto(String id, String type, String title, String description, String imageUrl,
                        int pricePoints, String sponsorId, Integer stockLeft, Instant availableUntil) {
}
