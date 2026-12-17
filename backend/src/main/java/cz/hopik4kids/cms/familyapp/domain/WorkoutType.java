package cz.hopik4kids.cms.familyapp.domain;

import java.util.Locale;

/** Workout type (docs/app-v2.md §1). */
public enum WorkoutType {
    RUN, RIDE, WALK, HIKE, GYM, OTHER;

    /** Value in the app API: lower-case. */
    public String api() {
        return name().toLowerCase(Locale.ROOT);
    }
}
