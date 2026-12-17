package cz.hopik4kids.cms.familyapp.schools;

import cz.hopik4kids.cms.familyapp.domain.SchoolKind;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Register CSV parsing on fixtures cut from the real exports (personal columns blanked). No network. */
class SchoolRegisterCsvTest {

    private static byte[] fixture(String name) throws IOException {
        try (InputStream in = SchoolRegisterCsvTest.class.getResourceAsStream("/schools/" + name)) {
            return in.readAllBytes();
        }
    }

    private static Map<String, SchoolRegisterCsv.Row> byId(List<SchoolRegisterCsv.Row> rows) {
        return rows.stream().collect(Collectors.toMap(SchoolRegisterCsv.Row::placeId, Function.identity()));
    }

    @Test
    void keepsOnlyPlacesOfTheKindAndCollapsesDuplicates() throws IOException {
        List<SchoolRegisterCsv.Row> ms = SchoolRegisterCsv.parse(fixture("ms.csv"), SchoolKind.KINDERGARTEN);
        // 32 A00 rows, one place listed three times; canteens (L11) and other facilities are skipped.
        assertThat(ms).hasSize(30);
        assertThat(ms).allMatch(r -> r.kind() == SchoolKind.KINDERGARTEN);
        assertThat(ms).extracting(SchoolRegisterCsv.Row::placeId).doesNotHaveDuplicates().contains("181032775");

        List<SchoolRegisterCsv.Row> zs = SchoolRegisterCsv.parse(fixture("zs.csv"), SchoolKind.PRIMARY);
        assertThat(zs).hasSize(20);
        // The kindergarten export also lists the primary-school places of combined "ZŠ a MŠ"; they are
        // only taken from it when asked for that kind (the import asks each export for its own kind).
        assertThat(SchoolRegisterCsv.parse(fixture("ms.csv"), SchoolKind.PRIMARY))
                .isNotEmpty().allMatch(r -> r.kind() == SchoolKind.PRIMARY);
    }

    @Test
    void buildsNameStreetCityAndDistrict() throws IOException {
        Map<String, SchoolRegisterCsv.Row> ms = byId(SchoolRegisterCsv.parse(fixture("ms.csv"), SchoolKind.KINDERGARTEN));

        SchoolRegisterCsv.Row plzen = ms.get("107543206");
        assertThat(plzen.name()).isEqualTo("37. mateřská škola"); // "\t\n" prefix in the register
        assertThat(plzen.street()).isEqualTo("Barvínková 403/18");
        assertThat(plzen.city()).isEqualTo("Plzeň");
        assertThat(plzen.district()).isEqualTo("Plzeň-město");
        assertThat(plzen.cityKey()).isEqualTo("CZ0323-plzen");
        assertThat(plzen.izo()).isNotBlank();
        assertThat(plzen.redIzo()).isNotBlank();
        assertThat(plzen.searchText()).isEqualTo("37. materska skola barvinkova 403/18 plzen");

        // No street: part of the municipality + house number.
        assertThat(ms.get("110012739").street()).isEqualTo("Petroupim 74");
        // No short name: the full name.
        assertThat(ms.get("250000482").name()).startsWith("Mateřská škola");
        // Without a street number only the house number.
        assertThat(ms.get("102754713").street()).isEqualTo("Sokolská 581");
    }

    @Test
    void normalisesCityNames() throws IOException {
        Map<String, SchoolRegisterCsv.Row> ms = byId(SchoolRegisterCsv.parse(fixture("ms.csv"), SchoolKind.KINDERGARTEN));

        // All of Prague is one city, whichever district or spelling.
        for (String id : List.of("161102441", "181110580", "181068397", "049625918", "181102196")) {
            assertThat(ms.get(id).city()).as(id).isEqualTo("Praha");
            assertThat(ms.get(id).cityKey()).as(id).isEqualTo("CZ0100-praha");
            assertThat(ms.get(id).district()).as(id).isEqualTo("Hlavní město Praha");
        }
        assertThat(ms.get("181085887").city()).isEqualTo("Hradec Králové"); // "- katastrální území Kluky"
        assertThat(ms.get("181085887").cityKey()).isEqualTo(ms.get("102754713").cityKey());
        assertThat(ms.get("181086212").city()).isEqualTo("Babice nad Svitavou"); // "obec Babice nad Svitavou,"
        assertThat(ms.get("181086212").cityKey()).isEqualTo(ms.get("107604329").cityKey());
        assertThat(ms.get("181063123").city()).isEqualTo("Děčín"); // "Děčín VIII - Dolní Oldřichov"
        // Same-named villages in different districts stay apart.
        assertThat(ms.get("107513684").cityKey()).isNotEqualTo(ms.get("107530678").cityKey());
        assertThat(ms.get("107513684").city()).isEqualTo(ms.get("107530678").city()).isEqualTo("Nová Ves");
    }

    @Test
    void cityTextRules() {
        assertThat(SchoolText.city("Praha 6,    k. ú. Ruzyně", null)).isEqualTo("Praha");
        assertThat(SchoolText.city("Strání - Květná", null)).isEqualTo("Strání");
        assertThat(SchoolText.city("p. č. 1093/10, vše v k.ú. Podolí u Brna", "Podolí")).isEqualTo("Podolí");
        assertThat(SchoolText.city("  ", "Brno")).isEqualTo("Brno");
        assertThat(SchoolText.fold("Hradec Králové")).isEqualTo("hradec kralove");
        assertThat(SchoolText.slug(" Ústí nad Labem ")).isEqualTo("usti-nad-labem");
    }

    @Test
    void unexpectedHeaderIsRejected() {
        byte[] csv = "﻿\"RED_IZO\";\"IČO\"\r\n\"1\";\"2\"\r\n".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> SchoolRegisterCsv.parse(csv, SchoolKind.KINDERGARTEN))
                .isInstanceOf(SchoolRegisterCsv.FormatException.class).hasMessageContaining("hlavičku");
        assertThatThrownBy(() -> SchoolRegisterCsv.parse(new byte[0], SchoolKind.KINDERGARTEN))
                .isInstanceOf(SchoolRegisterCsv.FormatException.class);
    }

    @Test
    void quotedFieldsMayContainSeparatorsQuotesAndNewlines() {
        List<List<String>> records = SchoolRegisterCsv.records("\"a;b\";\"say \"\"hi\"\"\";\"x\r\ny\"\r\n\"2\";\"\";\"\"\r\n");
        assertThat(records).containsExactly(List.of("a;b", "say \"hi\"", "x\r\ny"), List.of("2", "", ""));
    }
}
