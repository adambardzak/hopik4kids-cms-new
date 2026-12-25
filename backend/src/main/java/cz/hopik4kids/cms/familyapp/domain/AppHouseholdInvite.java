package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Invite for another adult to join the household (docs/app-v2.md §3.9). One per household: a new one replaces
 * the old. Single use, deleted when used.
 */
@Entity
@Table(name = "app_household_invite")
public class AppHouseholdInvite extends BaseEntity {

    @Column(name = "family_id", nullable = false, unique = true)
    private String familyId;

    @Column(name = "created_by_parent_id")
    private String createdByParentId;

    /** 6 chars without look-alikes, normalised like crew codes. */
    @Column(nullable = false, length = 16, unique = true)
    private String code;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public String getCreatedByParentId() {
        return createdByParentId;
    }

    public void setCreatedByParentId(String createdByParentId) {
        this.createdByParentId = createdByParentId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }
}
