package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;
import java.util.List;

/** Reward handover ("Výdej odměn", docs/family-app.md §6). Trainers never get parent e-mails. */
public final class PickupDtos {

    private PickupDtos() {
    }

    /** Either the QR {@code token} or the short {@code code} ({@code XXXX-XXXX}, case/dashes ignored). */
    public record ScanRequest(String token, String code) {
    }

    /** School fields null when the child has none. */
    public record ChildInfo(String nickname, String schoolId, String schoolName, String schoolCity) {
    }

    /** {@code parentEmails} is null for trainers. */
    public record PickupRow(String redemptionId, String rewardId, String rewardTitle, String rewardType,
                            String rewardImageUrl, String status, int pointsSpent, Instant createdAt,
                            Instant pickupDeadline, Instant handedOverAt, List<ChildInfo> children,
                            List<String> parentEmails) {
    }
}
