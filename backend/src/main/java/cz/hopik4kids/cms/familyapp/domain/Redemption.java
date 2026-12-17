package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.crypto.EncryptedStringConverter;
import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A family's purchase of a reward. {@code familyId} becomes null when the family is deleted: the row
 * stays for accounting, without a link to the person. The pickup token is stored twice: as a SHA-256
 * hash to find the redemption when the QR is scanned, and AES-GCM encrypted because the app shows
 * the QR again from {@code GET /app/api/redemptions}.
 */
@Entity
@Table(name = "redemption")
public class Redemption extends BaseEntity {

    @Column(name = "reward_id", nullable = false)
    private String rewardId;

    @Column(name = "family_id")
    private String familyId;

    /** The profile whose points paid (docs/app-v2.md §2); null once that profile was deleted. */
    @Column(name = "profile_id")
    private String profileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RedemptionStatus status;

    @Column(name = "points_spent", nullable = false)
    private int pointsSpent;

    @Column(length = 100)
    private String code;

    @Column(name = "pickup_token_hash", length = 64)
    private String pickupTokenHash;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "pickup_token", columnDefinition = "text")
    private String pickupToken;

    /** Short code (normalised, no dash), AES-GCM encrypted; the app shows it under the QR. */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "pickup_code", columnDefinition = "text")
    private String pickupCode;

    @Column(name = "pickup_code_hash", length = 64)
    private String pickupCodeHash;

    @Column(name = "pickup_deadline")
    private Instant pickupDeadline;

    /** Admin user id. */
    @Column(name = "handed_over_by")
    private String handedOverBy;

    @Column(name = "handed_over_at")
    private Instant handedOverAt;

    /** When the "pick it up soon" push was sent. */
    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    public String getRewardId() {
        return rewardId;
    }

    public void setRewardId(String rewardId) {
        this.rewardId = rewardId;
    }

    public String getProfileId() {
        return profileId;
    }

    public void setProfileId(String profileId) {
        this.profileId = profileId;
    }

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public RedemptionStatus getStatus() {
        return status;
    }

    public void setStatus(RedemptionStatus status) {
        this.status = status;
    }

    public int getPointsSpent() {
        return pointsSpent;
    }

    public void setPointsSpent(int pointsSpent) {
        this.pointsSpent = pointsSpent;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getPickupTokenHash() {
        return pickupTokenHash;
    }

    public void setPickupTokenHash(String pickupTokenHash) {
        this.pickupTokenHash = pickupTokenHash;
    }

    public String getPickupToken() {
        return pickupToken;
    }

    public void setPickupToken(String pickupToken) {
        this.pickupToken = pickupToken;
    }

    public Instant getPickupDeadline() {
        return pickupDeadline;
    }

    public void setPickupDeadline(Instant pickupDeadline) {
        this.pickupDeadline = pickupDeadline;
    }

    public String getHandedOverBy() {
        return handedOverBy;
    }

    public void setHandedOverBy(String handedOverBy) {
        this.handedOverBy = handedOverBy;
    }

    public Instant getHandedOverAt() {
        return handedOverAt;
    }

    public void setHandedOverAt(Instant handedOverAt) {
        this.handedOverAt = handedOverAt;
    }

    public Instant getReminderSentAt() {
        return reminderSentAt;
    }

    public void setReminderSentAt(Instant reminderSentAt) {
        this.reminderSentAt = reminderSentAt;
    }

    public String getPickupCode() {
        return pickupCode;
    }

    public void setPickupCode(String pickupCode) {
        this.pickupCode = pickupCode;
    }

    public String getPickupCodeHash() {
        return pickupCodeHash;
    }

    public void setPickupCodeHash(String pickupCodeHash) {
        this.pickupCodeHash = pickupCodeHash;
    }
}
