package cz.hopik4kids.cms.familyapp.domain;

import java.util.Locale;

/** Where a workout comes from: Apple Health, Health Connect or recorded in the app. */
public enum WorkoutSource {
    HEALTHKIT, HEALTH_CONNECT, APP;

    /** Value in the app API: lower-case. */
    public String api() {
        return name().toLowerCase(Locale.ROOT);
    }
}
