package cz.hopik4kids.cms.familyapp.domain;

/** Movement measured by a challenge. */
public enum ChallengeType {
    STEPS, DISTANCE, MANUAL,
    /** v2 (docs/app-v2.md §2): number of workouts, sum of minutes, sum of meters; optionally only some types. */
    WORKOUT_COUNT, WORKOUT_MINUTES, WORKOUT_DISTANCE;

    public boolean isWorkout() {
        return this == WORKOUT_COUNT || this == WORKOUT_MINUTES || this == WORKOUT_DISTANCE;
    }
}
