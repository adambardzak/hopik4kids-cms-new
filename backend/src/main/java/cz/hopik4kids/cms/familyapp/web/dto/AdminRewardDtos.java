package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;
import java.util.List;

/** Admin "Odměny" and "Sponzoři" (docs/family-app.md §6). */
public final class AdminRewardDtos {

    private AdminRewardDtos() {
    }

    public record SponsorRequest(String name, String logoMediaId, String websiteUrl) {
    }

    public record AdminSponsorDto(String id, String name, String logoMediaId, String logoUrl, String websiteUrl,
                                  Instant createdAt) {
    }

    /** {@code stockLeft} null = unlimited; {@code status} draft|published|archived (default draft). */
    public record RewardRequest(String type, String title, String description, String imageMediaId,
                                Integer pricePoints, String sponsorId, Integer stockLeft, Instant availableUntil,
                                Integer pickupDays, String status) {
    }

    public record AdminRewardDto(String id, String type, String title, String description, String imageMediaId,
                                 String imageUrl, int pricePoints, String sponsorId, Integer stockLeft,
                                 Instant availableUntil, Integer pickupDays, String status, Instant createdAt,
                                 long freeCodes, long usedCodes, long redemptions) {
    }

    public record CodesRequest(List<String> codes) {
    }

    /** {@code skipped} = duplicates within the upload or already stored; {@code invalid} = empty/too long/whitespace. */
    public record CodesImportResult(int imported, int skipped, int invalid, long freeCodes) {
    }
}
