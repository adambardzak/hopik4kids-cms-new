package cz.hopik4kids.cms.familyapp.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Admin "Domácnosti" (docs/family-app.md §6, docs/app-v2.md §5) DTOs. */
public final class AdminFamilyDtos {

    private AdminFamilyDtos() {
    }

    /** {@code subscriptionSource} store|manual, {@code null} without an active grant (see {@code SubscriptionDto}). */
    public record FamilyRow(String id, List<String> parentEmails, int childCount, int profileCount, long balance,
                            Instant createdAt, boolean subscriptionActive, String subscriptionSource) {
    }

    public record ParentRow(String id, String email, Instant createdAt, Instant lastSeenAt) {
    }

    /**
     * A profile of the household: {@code kind} adult|kindergarten|school, {@code parentEmail} whose adult profile it
     * is; school fields null without a school ({@code schoolKind} kindergarten|primary). Points per profile.
     */
    public record ProfileRow(String id, String kind, String nickname, String avatar, String parentEmail,
                             String schoolId, String schoolName, String schoolKind, String schoolStreet,
                             String schoolCity, int xp, int level, int nextLevelXp, PointsSummaryDto points,
                             long workoutCount, Instant createdAt) {
    }

    /** A crew ("parta") a profile of the household is in. */
    public record CrewInfo(String id, String name, String profileId, String profileNickname,
                           @JsonProperty("isOwner") boolean isOwner, int memberCount) {
    }

    /** {@code createdByName}: name of the admin who made an adjustment (from app_user). */
    public record LedgerRow(String id, String profileId, String profileNickname, int delta, String reason,
                            String challengeId, String challengeTitle,
                            String redemptionId, String note, String createdBy, Instant createdAt,
                            String createdByName) {
    }

    /**
     * {@code challengeType} steps|distance|manual and {@code goalKind} total|daily|manual tell the UI what
     * {@code current}/{@code target} mean: steps, meters, days that hit {@code dailyTarget}, or 0/1.
     */
    public record ProgressRow(String profileId, String profileNickname, String challengeId, String challengeTitle, String status, int current, int target,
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
                               List<ParentRow> parents, List<ProfileRow> profiles, List<CrewInfo> crews,
                               long balance, List<LedgerRow> ledger, List<ProgressRow> progress,
                               List<WorkoutDtos.AdminWorkoutRow> workouts,
                               SubscriptionInfo subscription, List<SubscriptionEventRow> subscriptionEvents) {
    }

    /** Free access through {@code until} (inclusive, Prague); {@code null} revokes it. */
    public record PremiumRequest(LocalDate until, String note) {
    }

    /** Points belong to a profile (docs/app-v2.md §1). */
    public record AdjustRequest(String profileId, Integer delta, String note) {
    }
}
