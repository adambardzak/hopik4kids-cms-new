package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.kernel.crypto.TokenGenerator;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Short pickup code, typed by a trainer when the QR can't be scanned: 8 characters from an alphabet
 * without look-alikes (no 0/O/1/I/L), shown as {@code XXXX-XXXX}, case-insensitive; dashes and spaces
 * are ignored. 31^8 ≈ 8.5·10^11 combinations; scans are rate-limited per admin user.
 */
public final class PickupCodes {

    static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    static final int LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PickupCodes() {
    }

    /** New code, normalised (8 chars, no dash). */
    public static String generate() {
        StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    /** Upper-case without dashes/whitespace; null if it can't be a pickup code. */
    public static String normalize(String input) {
        if (input == null) {
            return null;
        }
        String s = input.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (s.length() != LENGTH) {
            return null;
        }
        for (char ch : s.toCharArray()) {
            if (ALPHABET.indexOf(ch) < 0) {
                return null;
            }
        }
        return s;
    }

    public static String display(String normalized) {
        return normalized == null ? null : normalized.substring(0, 4) + "-" + normalized.substring(4);
    }

    public static String hash(String normalized) {
        return TokenGenerator.hash("pickup-code:" + normalized);
    }
}
