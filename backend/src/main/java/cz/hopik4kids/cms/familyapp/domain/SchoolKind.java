package cz.hopik4kids.cms.familyapp.domain;

import java.util.Locale;

/** Kind of a school from the MŠMT register; {@code registerCode} is its "Druh/Typ" code there. */
public enum SchoolKind {
    KINDERGARTEN("A00"), PRIMARY("B00");

    private final String registerCode;

    SchoolKind(String registerCode) {
        this.registerCode = registerCode;
    }

    public String registerCode() {
        return registerCode;
    }

    /** Value in the app API: {@code kindergarten} / {@code primary}. */
    public String api() {
        return name().toLowerCase(Locale.ROOT);
    }
}
