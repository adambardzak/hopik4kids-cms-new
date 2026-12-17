package cz.hopik4kids.cms.familyapp.domain;

import java.util.Locale;

/** OPEN until an admin removes the content or dismisses the report. */
public enum ReportStatus {
    OPEN, REMOVED, DISMISSED;

    /** Value in the app API: lower-case. */
    public String api() {
        return name().toLowerCase(Locale.ROOT);
    }
}
