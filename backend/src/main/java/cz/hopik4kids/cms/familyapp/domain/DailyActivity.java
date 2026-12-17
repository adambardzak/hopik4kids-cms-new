package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.LocalDate;

/** One parent's phone daily totals for a Prague day — the only health data that leaves the phone. */
@Entity
@Table(name = "daily_activity")
public class DailyActivity extends BaseEntity {

    @Column(name = "family_id", nullable = false)
    private String familyId;

    /** Whose phone sent it (docs/app-v2.md §2); one row per parent and day. */
    @Column(name = "parent_id", nullable = false)
    private String parentId;

    @Column(nullable = false)
    private LocalDate date;

    @Column(nullable = false)
    private int steps;

    @Column(name = "distance_meters", nullable = false)
    private int distanceMeters;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ActivitySource source;

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public String getParentId() {
        return parentId;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public int getSteps() {
        return steps;
    }

    public void setSteps(int steps) {
        this.steps = steps;
    }

    public int getDistanceMeters() {
        return distanceMeters;
    }

    public void setDistanceMeters(int distanceMeters) {
        this.distanceMeters = distanceMeters;
    }

    public ActivitySource getSource() {
        return source;
    }

    public void setSource(ActivitySource source) {
        this.source = source;
    }
}
