package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;
import java.util.List;

/** Admin "Rodiny" (docs/family-app.md §6) DTOs. */
public final class AdminFamilyDtos {

    private AdminFamilyDtos() {
    }

    public record FamilyRow(String id, List<String> parentEmails, int childCount, long balance, Instant createdAt) {
    }

    public record ParentRow(String id, String email, Instant createdAt, Instant lastSeenAt) {
    }

    public record ChildRow(String id, String nickname, String avatar, String classId, String className,
                           String kindergartenId, String kindergartenName) {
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

    public record FamilyDetail(String id, Instant createdAt, boolean leaderboardOptIn, String publicNickname,
                               List<ParentRow> parents, List<ChildRow> children, PointsSummaryDto points,
                               List<LedgerRow> ledger, List<ProgressRow> progress) {
    }

    public record AdjustRequest(Integer delta, String note) {
    }
}
