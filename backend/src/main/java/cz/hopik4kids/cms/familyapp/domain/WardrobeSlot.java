package cz.hopik4kids.cms.familyapp.domain;

import java.util.Locale;

/** Where an item sits on Hopík; COLOR is his fur colour. */
public enum WardrobeSlot {
    HAT, GLASSES, SCARF, SHIRT, SHOES, COLOR;

    /** Value in the app API: lower-case. */
    public String api() {
        return name().toLowerCase(Locale.ROOT);
    }
}
