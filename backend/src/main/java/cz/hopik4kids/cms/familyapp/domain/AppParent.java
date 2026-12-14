package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

/** Parent signed in to the mobile app. Only the e-mail is stored (GDPR). */
@Entity
@Table(name = "app_parent")
public class AppParent extends BaseEntity {

    @Column(name = "family_id", nullable = false)
    private String familyId;

    /** Always lower-case. */
    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public void setLastSeenAt(Instant lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }
}
