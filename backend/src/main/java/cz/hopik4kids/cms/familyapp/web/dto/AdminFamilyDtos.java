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

    public record LedgerRow(String id, int delta, String reason, String challengeId, String challengeTitle,
                            String redemptionId, String note, String createdBy, Instant createdAt) {
    }

    public record ProgressRow(String challengeId, String challengeTitle, String status, int current, int target,
                              Integer completedDays, Instant completedAt) {
    }

    public record FamilyDetail(String id, Instant createdAt, boolean leaderboardOptIn, String publicNickname,
                               List<ParentRow> parents, List<ChildRow> children, PointsSummaryDto points,
                               List<LedgerRow> ledger, List<ProgressRow> progress) {
    }

    public record AdjustRequest(Integer delta, String note) {
    }
}
