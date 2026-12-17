package cz.hopik4kids.cms.familyapp.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Admin "Rodiny" (docs/family-app.md §6) DTOs. */
public final class AdminFamilyDtos {

    private AdminFamilyDtos() {
    }

    /** {@code subscriptionSource} store|manual, {@code null} without an active grant (see {@code SubscriptionDto}). */
    public record FamilyRow(String id, List<String> parentEmails, int childCount, long balance, Instant createdAt,
                            boolean subscriptionActive, String subscriptionSource) {
    }

    public record ParentRow(String id, String email, Instant createdAt, Instant lastSeenAt) {
    }

    /** School fields are null when the child has none; {@code schoolKind} kindergarten|primary. */
    public record ChildRow(String id, String nickname, String avatar, String schoolId, String schoolName,
                           String schoolKind, String schoolStreet, String schoolCity) {
    }

    /** One of the family's crews ("parta"). */
    public record CrewInfo(String id, String name, @JsonProperty("isOwner") boolean isOwner, int memberCount) {
    }

    /** {@code createdByName}: name of the admin who made an adjustment (from app_user). */
    public record LedgerRow(String id, int delta, String reason, String challengeId, String challengeTitle,
                            String redemptionId, String note, String createdBy, Instant createdAt,
                            String createdByName) {
    }

    /**
     * {@code challengeType} steps|distance|manual and {@code goalKind} total|daily|manual tell the UI what
     * {@code current}/{@code target} mean: steps, meters, days that hit {@code dailyTarget}, or 0/1.
     */
    public record ProgressRow(String challengeId, String challengeTitle, String status, int current, int target,
                              Integer completedDays, Instant completedAt, String challengeType, String goalKind,
                              Integer dailyTarget, Integer requiredDays) {
    }

    /**
     * The app's {@code SubscriptionDto} plus both underlying dates. {@code manualUntil} is the end (23:59:59
     * Prague) of the day the admin picked.
     */
    public record SubscriptionInfo(boolean active, boolean required, Instant until, String source,
                                   Instant storeUntil, Instant manualUntil, String manualNote) {
    }

    /** A RevenueCat webhook event (docs/family-app.md §10), without the raw payload. */
    public record SubscriptionEventRow(String id, String type, String productId, String store, String environment,
                                       Instant expiresAt, Instant receivedAt) {
    }

    public record FamilyDetail(String id, Instant createdAt, boolean leaderboardOptIn, String publicNickname,
                               List<ParentRow> parents, List<ChildRow> children, List<CrewInfo> crews,
                               PointsSummaryDto points,
                               List<LedgerRow> ledger, List<ProgressRow> progress,
                               SubscriptionInfo subscription, List<SubscriptionEventRow> subscriptionEvents) {
    }

    /** Free access through {@code until} (inclusive, Prague); {@code null} revokes it. */
    public record PremiumRequest(LocalDate until, String note) {
    }

    public record AdjustRequest(Integer delta, String note) {
    }
}
