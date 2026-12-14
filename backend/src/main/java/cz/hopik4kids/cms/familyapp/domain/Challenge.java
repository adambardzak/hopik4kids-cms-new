package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

/** Weekly movement challenge (docs/family-app.md §3). Dates are Europe/Prague days. */
@Entity
@Table(name = "challenge")
public class Challenge extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChallengeType type;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String description = "";

    @Enumerated(EnumType.STRING)
    @Column(name = "goal_kind", nullable = false, length = 20)
    private GoalKind goalKind;

    /** TOTAL: steps or meters over the whole period. */
    @Column
    private Integer target;

    /** DAILY: steps or meters per day. */
    @Column(name = "daily_target")
    private Integer dailyTarget;

    /** DAILY: days that must hit {@link #dailyTarget}. */
    @Column(name = "required_days")
    private Integer requiredDays;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    /** Uploads after this moment no longer count. */
    @Column(name = "sync_grace_until", nullable = false)
    private Instant syncGraceUntil;

    @Column(nullable = false)
    private int points;

    @Column(name = "sponsor_id")
    private String sponsorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChallengeStatus status = ChallengeStatus.DRAFT;

    @Column(name = "published_at")
    private Instant publishedAt;

    /** When families were notified that the challenge started (push). */
    @Column(name = "announced_at")
    private Instant announcedAt;

    public ChallengeType getType() {
        return type;
    }

    public void setType(ChallengeType type) {
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public GoalKind getGoalKind() {
        return goalKind;
    }

    public void setGoalKind(GoalKind goalKind) {
        this.goalKind = goalKind;
    }

    public Integer getTarget() {
        return target;
    }

    public void setTarget(Integer target) {
        this.target = target;
    }

    public Integer getDailyTarget() {
        return dailyTarget;
    }

    public void setDailyTarget(Integer dailyTarget) {
        this.dailyTarget = dailyTarget;
    }

    public Integer getRequiredDays() {
        return requiredDays;
    }

    public void setRequiredDays(Integer requiredDays) {
        this.requiredDays = requiredDays;
    }

    public LocalDate getStartsOn() {
        return startsOn;
    }

    public void setStartsOn(LocalDate startsOn) {
        this.startsOn = startsOn;
    }

    public LocalDate getEndsOn() {
        return endsOn;
    }

    public void setEndsOn(LocalDate endsOn) {
        this.endsOn = endsOn;
    }

    public Instant getSyncGraceUntil() {
        return syncGraceUntil;
    }

    public void setSyncGraceUntil(Instant syncGraceUntil) {
        this.syncGraceUntil = syncGraceUntil;
    }

    public int getPoints() {
        return points;
    }

    public void setPoints(int points) {
        this.points = points;
    }

    public String getSponsorId() {
        return sponsorId;
    }

    public void setSponsorId(String sponsorId) {
        this.sponsorId = sponsorId;
    }

    public ChallengeStatus getStatus() {
        return status;
    }

    public void setStatus(ChallengeStatus status) {
        this.status = status;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public Instant getAnnouncedAt() {
        return announcedAt;
    }

    public void setAnnouncedAt(Instant announcedAt) {
        this.announcedAt = announcedAt;
    }
}
