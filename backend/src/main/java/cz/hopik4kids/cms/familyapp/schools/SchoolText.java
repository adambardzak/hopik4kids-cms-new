package cz.hopik4kids.cms.familyapp.schools;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Text clean-up shared by the import and the search: whitespace, diacritics, slugs, city names. */
public final class SchoolText {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");
    private static final Pattern PRAGUE_DISTRICT = Pattern.compile("^Praha\\s+\\d+.*");
    private static final Pattern ROMAN_PART = Pattern.compile("\\s+[IVXL]+$");
    private static final Pattern NOT_A_NAME = Pattern.compile(".*(\\d|k\\.\\s*ú\\.|katastr|p\\.\\s*č\\.).*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private SchoolText() {
    }

    /** Trimmed, inner whitespace (tabs, newlines, double spaces) collapsed; null for blank. */
    public static String clean(String s) {
        if (s == null) {
            return null;
        }
        String out = SPACES.matcher(s).replaceAll(" ").trim();
        return out.isEmpty() ? null : out;
    }

    /** Lower-case without diacritics ("Plzeň" → "plzen"), for diacritics-insensitive matching. */
    public static String fold(String s) {
        if (s == null) {
            return "";
        }
        return MARKS.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /** {@code fold} with anything but letters and digits as single dashes ("Hradec Králové" → "hradec-kralove"). */
    public static String slug(String s) {
        String out = NON_ALNUM.matcher(fold(s)).replaceAll("-");
        int start = 0;
        int end = out.length();
        while (start < end && out.charAt(start) == '-') {
            start++;
        }
        while (end > start && out.charAt(end - 1) == '-') {
            end--;
        }
        return out.substring(start, end);
    }

    /**
     * Municipality name from the register's free-text "Obec": most rows are clean ("Plzeň"), a few carry
     * extra detail that would split a city in two ("Praha 9 - Vinoř", "Hradec Králové - katastrální
     * území Kluky", "obec Babice nad Svitavou,", "Děčín VIII - Dolní Oldřichov"). Cut at the first comma or
     * " - ", fold Prague's numbered districts into "Praha", drop a Roman-numeral town part. Values that still
     * don't look like a name (parcel numbers, cadastral areas) fall back to {@code fallback}, the school's
     * own municipality. Null when neither gives anything.
     */
    public static String city(String raw, String fallback) {
        String c = cityPart(raw);
        if (c == null || NOT_A_NAME.matcher(c).matches()) {
            String f = cityPart(fallback);
            if (f != null && !NOT_A_NAME.matcher(f).matches()) {
                return f;
            }
            return c != null ? c : f;
        }
        return c;
    }

    private static String cityPart(String raw) {
        String c = clean(raw);
        if (c == null) {
            return null;
        }
        if (c.regionMatches(true, 0, "obec ", 0, 5)) {
            c = c.substring(5);
        }
        int comma = c.indexOf(',');
        if (comma >= 0) {
            c = c.substring(0, comma);
        }
        int dash = c.indexOf(" - ");
        if (dash >= 0) {
            c = c.substring(0, dash);
        }
        c = c.trim();
        if (PRAGUE_DISTRICT.matcher(c).matches()) {
            return "Praha";
        }
        c = ROMAN_PART.matcher(c).replaceAll("");
        return c.isEmpty() ? null : c;
    }
}
