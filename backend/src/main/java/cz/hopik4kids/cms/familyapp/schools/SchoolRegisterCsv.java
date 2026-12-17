package cz.hopik4kids.cms.familyapp.schools;

import cz.hopik4kids.cms.familyapp.domain.SchoolKind;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses the register's CSV export of teaching places ("MISTA_VYUKY", docs/family-app.md §11): UTF-8 with
 * BOM, {@code ;}-separated, every field quoted (quotes doubled inside, newlines allowed). Rows of other
 * facilities of the same organisation (school canteen, after-school club…) are skipped; only rows whose
 * "Druh/Typ" is the kind's code are kept. Duplicate place ids collapse into the last row. Personal data
 * in the export (director, phones, e-mails) is never read.
 */
public final class SchoolRegisterCsv {

    /** The export's header, exactly. A different header aborts the import (the format changed). */
    static final List<String> HEADER = List.of("RED_IZO", "IČO", "Zřizovatel", "Území", "Kraj", "Správní úřad",
            "ORP", "Plný název", "Zkrácený název", "Ulice", "Č. p.", "Č. or.", "Část obce", "PSČ", "Místo",
            "Telefon", "Fax", "Email 1", "Email 2", "WWW", "Ředitel", "IZO", "Druh/Typ", "Název", "Škola - Ulice",
            "Škola - Č. p.", "Škola - Č. or.", "Škola - Část obce", "Škola - PSČ", "Škola - Místo",
            "Škola - Kód RÚIAN", "Kapacita", "ID místa (p_izo)", "Typ místa", "Místo - Ulice", "Místo - Č. p.",
            "Místo - Č. or.", "Místo - Část obce", "Místo - PSČ", "Místo - Obec", "Místo - Kód RÚIAN");

    private static final int RED_IZO = 0;
    private static final int DISTRICT = 3;
    private static final int FULL_NAME = 7;
    private static final int SHORT_NAME = 8;
    private static final int IZO = 21;
    private static final int KIND = 22;
    private static final int SCHOOL_CITY = 29;
    private static final int PLACE_ID = 32;
    private static final int PLACE_STREET = 34;
    private static final int PLACE_HOUSE_NO = 35;
    private static final int PLACE_STREET_NO = 36;
    private static final int PLACE_PART = 37;
    private static final int PLACE_CITY = 39;

    private SchoolRegisterCsv() {
    }

    /** A teaching place ready to upsert; {@code placeId} becomes {@code school.id}. */
    public record Row(String placeId, SchoolKind kind, String izo, String redIzo, String name, String street,
                      String city, String district, String cityKey, String searchText) {
    }

    /** Thrown when the file isn't the expected export; the import then changes nothing. */
    public static class FormatException extends RuntimeException {
        public FormatException(String message) {
            super(message);
        }
    }

    public static List<Row> parse(byte[] csv, SchoolKind kind) {
        String text = new String(csv, StandardCharsets.UTF_8);
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        List<List<String>> records = records(text);
        if (records.isEmpty()) {
            throw new FormatException("Soubor je prázdný");
        }
        List<String> header = records.get(0).stream().map(String::trim).toList();
        if (!header.equals(HEADER)) {
            throw new FormatException("Soubor nemá očekávanou hlavičku exportu míst výuky z rejstříku škol");
        }
        Map<String, Row> byPlace = new LinkedHashMap<>();
        for (int i = 1; i < records.size(); i++) {
            List<String> r = records.get(i);
            if (r.size() != HEADER.size() || !kind.registerCode().equals(r.get(KIND).trim())) {
                continue;
            }
            Row row = row(r, kind);
            if (row != null) {
                byPlace.put(row.placeId(), row);
            }
        }
        return new ArrayList<>(byPlace.values());
    }

    private static Row row(List<String> r, SchoolKind kind) {
        String placeId = SchoolText.clean(r.get(PLACE_ID));
        String name = SchoolText.clean(r.get(SHORT_NAME));
        if (name == null) {
            name = SchoolText.clean(r.get(FULL_NAME));
        }
        String districtKey = Districts.key(r.get(DISTRICT));
        // Anything in one of Prague's districts is in Prague, whatever the free-text "Obec" says.
        String city = Districts.PRAGUE.equals(districtKey) ? "Praha"
                : SchoolText.city(r.get(PLACE_CITY), r.get(SCHOOL_CITY));
        if (placeId == null || placeId.length() > 36 || name == null || city == null) {
            return null;
        }
        name = cut(name, 255);
        city = cut(city, 120);
        String street = cut(street(r), 255);
        String cityKey = cut(districtKey + "-" + SchoolText.slug(city), 160);
        String searchText = SchoolText.fold(String.join(" ", name, street == null ? "" : street, city));
        return new Row(placeId, kind, nonNull(SchoolText.clean(r.get(IZO))), nonNull(SchoolText.clean(r.get(RED_IZO))),
                name, street, city, cut(Districts.name(r.get(DISTRICT)), 120), cityKey, searchText);
    }

    /** "Lazaretní 1290/25"; without a street the part of the municipality ("Kluky 25"); null if neither. */
    static String street(List<String> r) {
        String houseNo = SchoolText.clean(r.get(PLACE_HOUSE_NO));
        String streetNo = SchoolText.clean(r.get(PLACE_STREET_NO));
        String number = houseNo == null ? streetNo : streetNo == null ? houseNo : houseNo + "/" + streetNo;
        String base = SchoolText.clean(r.get(PLACE_STREET));
        if (base == null) {
            base = SchoolText.clean(r.get(PLACE_PART));
        }
        if (base == null) {
            return null;
        }
        return number == null ? base : base + " " + number;
    }

    /** RFC 4180 records with {@code ;} as separator; CRLF or LF line ends; blank lines skipped. */
    static List<List<String>> records(String text) {
        List<List<String>> out = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean any = false;
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < n && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                quoted = true;
                any = true;
            } else if (c == ';') {
                fields.add(field.toString());
                field.setLength(0);
                any = true;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < n && text.charAt(i + 1) == '\n') {
                    i++;
                }
                if (any || field.length() > 0) {
                    fields.add(field.toString());
                    out.add(fields);
                }
                fields = new ArrayList<>();
                field.setLength(0);
                any = false;
            } else {
                field.append(c);
                any = true;
            }
        }
        if (any || field.length() > 0) {
            fields.add(field.toString());
            out.add(fields);
        }
        return out;
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max).trim();
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }
}
