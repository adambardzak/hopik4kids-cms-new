package cz.hopik4kids.cms.familyapp.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** A reaction of a profile (of the reader's household) to a workout; one per kind. */
@Entity
@Table(name = "workout_reaction")
public class WorkoutReaction extends BaseEntity {

    @Column(name = "workout_id", nullable = false)
    private String workoutId;

    @Column(name = "profile_id", nullable = false)
    private String profileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 10)
    private ReactionKind kind;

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

    public ReactionKind getKind() {
        return kind;
    }

    public void setKind(ReactionKind kind) {
        this.kind = kind;
    }
}
