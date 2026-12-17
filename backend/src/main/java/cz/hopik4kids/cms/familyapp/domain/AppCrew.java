package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Crew ("parta", docs/family-app.md §4.11): profiles (docs/app-v2.md §1) joined by an invite code. */
@Entity
@Table(name = "app_crew")
public class AppCrew extends BaseEntity {

    /** One of {@code CrewNames.ALL}. */
    @Column(nullable = false, length = 60)
    private String name;

    /** 6 chars without look-alikes, normalised (upper-case, no dash). */
    @Column(name = "invite_code", nullable = false, length = 6, unique = true)
    private String inviteCode;

    @Column(name = "owner_profile_id", nullable = false, length = 36)
    private String ownerProfileId;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getInviteCode() {
        return inviteCode;
    }

    public void setInviteCode(String inviteCode) {
        this.inviteCode = inviteCode;
    }

    public String getOwnerProfileId() {
        return ownerProfileId;
    }

    public void setOwnerProfileId(String ownerProfileId) {
        this.ownerProfileId = ownerProfileId;
    }
}
