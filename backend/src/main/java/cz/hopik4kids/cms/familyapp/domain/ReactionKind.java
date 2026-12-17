package cz.hopik4kids.cms.familyapp.domain;

import java.util.Locale;

/** Reaction to a workout; there are no comments (docs/app-v2.md §1). */
public enum ReactionKind {
    STRONG, FIRE, CLAP;

    /** Value in the app API: lower-case. */
    public String api() {
        return name().toLowerCase(Locale.ROOT);
    }
}
