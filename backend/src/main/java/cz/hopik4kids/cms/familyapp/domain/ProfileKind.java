package cz.hopik4kids.cms.familyapp.domain;

import java.util.Locale;

/** Who a profile is (docs/app-v2.md §1): an adult, a kindergarten child or a school child. */
public enum ProfileKind {
    ADULT, KINDERGARTEN, SCHOOL;

    /** Value in the app API: lower-case. */
    public String api() {
        return name().toLowerCase(Locale.ROOT);
    }
}
