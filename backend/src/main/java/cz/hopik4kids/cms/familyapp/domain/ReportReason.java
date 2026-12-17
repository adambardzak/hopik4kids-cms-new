package cz.hopik4kids.cms.familyapp.domain;

import java.util.Locale;

/** Why content was reported. */
public enum ReportReason {
    INAPPROPRIATE, SPAM, PRIVACY, OTHER;

    /** Value in the app API: lower-case. */
    public String api() {
        return name().toLowerCase(Locale.ROOT);
    }
}
