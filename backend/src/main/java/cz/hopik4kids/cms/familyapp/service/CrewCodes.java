package cz.hopik4kids.cms.familyapp.service;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Crew invite code: 6 characters without look-alikes (no 0/O/1/I/L), same alphabet as pickup codes.
 * 31^6 ≈ 8.9·10^8 combinations; preview and join are rate-limited per family.
 */
public final class CrewCodes {

    static final int LENGTH = 6;
    private static final SecureRandom RANDOM = new SecureRandom();

    private CrewCodes() {
    }

    public static String generate() {
        StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(PickupCodes.ALPHABET.charAt(RANDOM.nextInt(PickupCodes.ALPHABET.length())));
        }
        return sb.toString();
    }

    /** Upper-case without spaces and dashes; null if it can't be a crew code. */
    public static String normalize(String input) {
        if (input == null) {
            return null;
        }
        String s = input.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (s.length() != LENGTH) {
            return null;
        }
        for (char ch : s.toCharArray()) {
            if (PickupCodes.ALPHABET.indexOf(ch) < 0) {
                return null;
            }
        }
        return s;
    }
}
