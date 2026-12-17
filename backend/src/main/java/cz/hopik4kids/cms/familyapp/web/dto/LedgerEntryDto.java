package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;

import java.time.Instant;
import java.util.Locale;

/** Mobile {@code PointsLedgerEntry}; {@code profileId} since v2, {@code familyId} = the profile's household (v1). */
public record LedgerEntryDto(String id, String profileId, String familyId, int delta, String reason, String challengeId,
                             String redemptionId, Instant createdAt) {

    public static LedgerEntryDto from(PointsLedgerEntry e, String familyId) {
        return new LedgerEntryDto(e.getId(), e.getProfileId(), familyId, e.getDelta(),
                e.getReason().name().toLowerCase(Locale.ROOT), e.getChallengeId(), e.getRedemptionId(), e.getCreatedAt());
    }
}
