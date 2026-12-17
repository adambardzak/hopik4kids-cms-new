package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

/** One run of the school register import (docs/family-app.md §11), shown in the admin "Školy". */
@Entity
@Table(name = "school_import")
public class SchoolImport extends BaseEntity {

    public static final String SOURCE_REGISTER = "REGISTER";
    public static final String SOURCE_UPLOAD = "UPLOAD";
    public static final String RUNNING = "RUNNING";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String FAILED = "FAILED";

    @Column(nullable = false, length = 16)
    private String source;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(nullable = false, length = 64)
    private String kinds;

    @Column(name = "finished_at")
    private Instant finishedAt;

    private Integer kindergartens;

    @Column(name = "primary_schools")
    private Integer primarySchools;

    private Integer inserted;

    private Integer updated;

    private Integer deactivated;

    @Column(columnDefinition = "text")
    private String message;

    @Column(name = "triggered_by", length = 36)
    private String triggeredBy;

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getKinds() {
        return kinds;
    }

    public void setKinds(String kinds) {
        this.kinds = kinds;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public void setFinishedAt(Instant finishedAt) {
        this.finishedAt = finishedAt;
    }

    public Integer getKindergartens() {
        return kindergartens;
    }

    public void setKindergartens(Integer kindergartens) {
        this.kindergartens = kindergartens;
    }

    public Integer getPrimarySchools() {
        return primarySchools;
    }

    public void setPrimarySchools(Integer primarySchools) {
        this.primarySchools = primarySchools;
    }

    public Integer getInserted() {
        return inserted;
    }

    public void setInserted(Integer inserted) {
        this.inserted = inserted;
    }

    public Integer getUpdated() {
        return updated;
    }

    public void setUpdated(Integer updated) {
        this.updated = updated;
    }

    public Integer getDeactivated() {
        return deactivated;
    }

    public void setDeactivated(Integer deactivated) {
        this.deactivated = deactivated;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getTriggeredBy() {
        return triggeredBy;
    }

    public void setTriggeredBy(String triggeredBy) {
        this.triggeredBy = triggeredBy;
    }
}
