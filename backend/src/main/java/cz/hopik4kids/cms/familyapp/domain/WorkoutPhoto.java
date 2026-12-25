package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Photo of an adult workout (max 4), a re-encoded JPEG without EXIF. New photos are files in the private photo
 * directory ({@code fileName}, served through signed URLs, see {@code PhotoUrls}); photos uploaded before V41 live
 * in the public media table ({@code mediaId}).
 */
@Entity
@Table(name = "workout_photo")
public class WorkoutPhoto extends BaseEntity {

    @Column(name = "workout_id", nullable = false)
    private String workoutId;

    @Column(name = "media_id")
    private String mediaId;

    @Column(name = "file_name", length = 64)
    private String fileName;

    @Column(nullable = false)
    private int position;

    /** Hidden by an admin after a report. */
    @Column(name = "removed_at")
    private Instant removedAt;

    @Column(name = "removed_by")
    private String removedBy;

    public String getWorkoutId() {
        return workoutId;
    }

    public void setWorkoutId(String workoutId) {
        this.workoutId = workoutId;
    }

    public String getMediaId() {
        return mediaId;
    }

    public void setMediaId(String mediaId) {
        this.mediaId = mediaId;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public Instant getRemovedAt() {
        return removedAt;
    }

    public void setRemovedAt(Instant removedAt) {
        this.removedAt = removedAt;
    }

    public String getRemovedBy() {
        return removedBy;
    }

    public void setRemovedBy(String removedBy) {
        this.removedBy = removedBy;
    }
}
