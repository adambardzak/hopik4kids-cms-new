package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A profile in a crew; {@code createdAt} is when it joined (ownership passes to the longest-standing member). */
@Entity
@Table(name = "app_crew_member")
public class AppCrewMember extends BaseEntity {

    @Column(name = "crew_id", nullable = false, length = 36)
    private String crewId;

    /** Unique per crew; a profile can be in several crews (up to {@code app.family.crew-max-per-family}). */
    @Column(name = "profile_id", nullable = false, length = 36)
    private String profileId;

    public String getCrewId() {
        return crewId;
    }

    public void setCrewId(String crewId) {
        this.crewId = crewId;
    }

    public String getProfileId() {
        return profileId;
    }

    public void setProfileId(String profileId) {
        this.profileId = profileId;
    }
}
