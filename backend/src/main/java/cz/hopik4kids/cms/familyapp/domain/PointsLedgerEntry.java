package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** Every points movement. Balance is the sum of deltas, never stored on its own. */
@Entity
@Table(name = "points_ledger")
public class PointsLedgerEntry extends BaseEntity {

    @Column(name = "profile_id", nullable = false)
    private String profileId;

    @Column(nullable = false)
    private int delta;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PointsReason reason;

    @Column(name = "challenge_id")
    private String challengeId;

    @Column(name = "redemption_id")
    private String redemptionId;

    @Column(columnDefinition = "text")
    private String note;

    /** Admin user id for ADMIN_ADJUSTMENT. */
    @Column(name = "created_by")
    private String createdBy;

    public String getProfileId() {
        return profileId;
    }

    public void setProfileId(String profileId) {
        this.profileId = profileId;
    }

    public int getDelta() {
        return delta;
    }

    public void setDelta(int delta) {
        this.delta = delta;
    }

    public PointsReason getReason() {
        return reason;
    }

    public void setReason(PointsReason reason) {
        this.reason = reason;
    }

    public String getChallengeId() {
        return challengeId;
    }

    public void setChallengeId(String challengeId) {
        this.challengeId = challengeId;
    }

    public String getRedemptionId() {
        return redemptionId;
    }

    public void setRedemptionId(String redemptionId) {
        this.redemptionId = redemptionId;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }
}
