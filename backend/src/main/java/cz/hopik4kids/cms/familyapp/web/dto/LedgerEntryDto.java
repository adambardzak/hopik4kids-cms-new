package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;

import java.time.Instant;
import java.util.Locale;

/** Mobile {@code PointsLedgerEntry}. */
public record LedgerEntryDto(String id, String familyId, int delta, String reason, String challengeId,
                             String redemptionId, Instant createdAt) {

    public static LedgerEntryDto from(PointsLedgerEntry e) {
        return new LedgerEntryDto(e.getId(), e.getFamilyId(), e.getDelta(), e.getReason().name().toLowerCase(Locale.ROOT),
                e.getChallengeId(), e.getRedemptionId(), e.getCreatedAt());
    }
}
