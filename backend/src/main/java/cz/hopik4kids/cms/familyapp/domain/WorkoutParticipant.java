package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A profile that took part in a workout, with the XP it got for it (after the caps). */
@Entity
@Table(name = "workout_participant")
public class WorkoutParticipant extends BaseEntity {

    @Column(name = "workout_id", nullable = false)
    private String workoutId;

    @Column(name = "profile_id", nullable = false)
    private String profileId;

    @Column(name = "xp_awarded", nullable = false)
    private int xpAwarded;

    public String getWorkoutId() {
        return workoutId;
    }

    public void setWorkoutId(String workoutId) {
        this.workoutId = workoutId;
    }

    public String getProfileId() {
        return profileId;
    }

    public void setProfileId(String profileId) {
        this.profileId = profileId;
    }

    public int getXpAwarded() {
        return xpAwarded;
    }

    public void setXpAwarded(int xpAwarded) {
        this.xpAwarded = xpAwarded;
    }
}
