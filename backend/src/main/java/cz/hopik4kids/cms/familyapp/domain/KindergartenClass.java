package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A real class in a kindergarten (e.g. "Berušky"); children in the family app pick one (docs/family-app.md §2). */
@Entity
@Table(name = "kindergarten_class")
public class KindergartenClass extends BaseEntity {

    /** Kindergarten = {@code location.id}. */
    @Column(name = "location_id", nullable = false)
    private String locationId;

    @Column(nullable = false, length = 100)
    private String name;

    /** Inactive classes are hidden from the app but kept for existing children. */
    @Column(nullable = false)
    private boolean active = true;

    public String getLocationId() {
        return locationId;
    }

    public void setLocationId(String locationId) {
        this.locationId = locationId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
