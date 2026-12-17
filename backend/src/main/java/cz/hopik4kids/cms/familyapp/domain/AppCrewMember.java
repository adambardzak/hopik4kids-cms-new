package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A family in a crew; {@code createdAt} is when it joined (ownership passes to the longest-standing member). */
@Entity
@Table(name = "app_crew_member")
public class AppCrewMember extends BaseEntity {

    @Column(name = "crew_id", nullable = false, length = 36)
    private String crewId;

    /** Unique per crew; a family can be in several crews (up to {@code app.family.crew-max-per-family}). */
    @Column(name = "family_id", nullable = false, length = 36)
    private String familyId;

    public String getCrewId() {
        return crewId;
    }

    public void setCrewId(String crewId) {
        this.crewId = crewId;
    }

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }
}
