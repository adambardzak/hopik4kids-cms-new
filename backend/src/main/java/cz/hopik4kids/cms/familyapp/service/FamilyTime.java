package cz.hopik4kids.cms.familyapp.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Challenge days, the daily points cap and activity dates all use the Prague calendar day. */
public final class FamilyTime {

    public static final ZoneId ZONE = ZoneId.of("Europe/Prague");

    private FamilyTime() {
    }

    public static LocalDate today(Instant now) {
        return LocalDate.ofInstant(now, ZONE);
    }

    public static Instant startOf(LocalDate day) {
        return day.atStartOfDay(ZONE).toInstant();
    }
}
