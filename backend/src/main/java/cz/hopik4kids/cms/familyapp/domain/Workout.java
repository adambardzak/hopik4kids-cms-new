package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A workout imported from Apple Health / Health Connect or recorded in the app (docs/app-v2.md §2).
 * {@code deletedAt} = soft-deleted by the household or removed by an admin; a deleted import is never imported again.
 */
@Entity
@Table(name = "workout")
public class Workout extends BaseEntity {

    @Column(name = "family_id", nullable = false)
    private String familyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private WorkoutSource source;

    /** Record id in Health; unique per household (import dedup). */
    @Column(name = "external_id", length = 128)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 10)
    private WorkoutType type;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at", nullable = false)
    private Instant endedAt;

    @Column(name = "duration_sec", nullable = false)
    private int durationSec;

    @Column(name = "moving_sec")
    private Integer movingSec;

    @Column(name = "distance_m")
    private Integer distanceM;

    @Column(name = "elevation_gain_m")
    private Integer elevationGainM;

    @Column(name = "avg_heart_rate")
    private Integer avgHeartRate;

    @Column(name = "max_heart_rate")
    private Integer maxHeartRate;

    @Column(name = "calories")
    private Integer calories;

    @Column(length = 80)
    private String title;

    /** Google encoded polyline (precision 5), full; see {@code RoutePrivacy} for what others get. */
    @Column(columnDefinition = "text")
    private String route;

    /** "minLat,minLng,maxLat,maxLng". */
    @Column(name = "route_bbox", length = 100)
    private String routeBbox;

    @Column(name = "created_by_parent_id")
    private String createdByParentId;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public WorkoutSource getSource() {
        return source;
    }

    public void setSource(WorkoutSource source) {
        this.source = source;
    }

    public String getExternalId() {
        return externalId;
    }

    public void setExternalId(String externalId) {
        this.externalId = externalId;
    }

    public WorkoutType getType() {
        return type;
    }

    public void setType(WorkoutType type) {
        this.type = type;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(Instant endedAt) {
        this.endedAt = endedAt;
    }

    public int getDurationSec() {
        return durationSec;
    }

    public void setDurationSec(int durationSec) {
        this.durationSec = durationSec;
    }

    public Integer getMovingSec() {
        return movingSec;
    }

    public void setMovingSec(Integer movingSec) {
        this.movingSec = movingSec;
    }

    public Integer getDistanceM() {
        return distanceM;
    }

    public void setDistanceM(Integer distanceM) {
        this.distanceM = distanceM;
    }

    public Integer getElevationGainM() {
        return elevationGainM;
    }

    public void setElevationGainM(Integer elevationGainM) {
        this.elevationGainM = elevationGainM;
    }

    public Integer getAvgHeartRate() {
        return avgHeartRate;
    }

    public void setAvgHeartRate(Integer avgHeartRate) {
        this.avgHeartRate = avgHeartRate;
    }

    public Integer getMaxHeartRate() {
        return maxHeartRate;
    }

    public void setMaxHeartRate(Integer maxHeartRate) {
        this.maxHeartRate = maxHeartRate;
    }

    public Integer getCalories() {
        return calories;
    }

    public void setCalories(Integer calories) {
        this.calories = calories;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getRoute() {
        return route;
    }

    public void setRoute(String route) {
        this.route = route;
    }

    public String getRouteBbox() {
        return routeBbox;
    }

    public void setRouteBbox(String routeBbox) {
        this.routeBbox = routeBbox;
    }

    public String getCreatedByParentId() {
        return createdByParentId;
    }

    public void setCreatedByParentId(String createdByParentId) {
        this.createdByParentId = createdByParentId;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
