package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.domain.SchoolImport;
import cz.hopik4kids.cms.familyapp.domain.SchoolKind;
import cz.hopik4kids.cms.familyapp.repository.SchoolImportRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.schools.SchoolImportService;
import cz.hopik4kids.cms.familyapp.schools.SchoolRegisterCsv;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** School register import (upsert, deactivate, abort guard, admin triggers) and the app's city → school pick. */
class SchoolsTest extends FamilyAppTestBase {

    @Autowired SchoolRepository schools;
    @Autowired SchoolImportRepository imports;

    String token;

    @BeforeEach
    void setUp() throws Exception {
        token = signIn(uniqueEmail());
    }

    // --- import ---------------------------------------------------------------------

    @Test
    void reimportUpdatesAndDeactivatesMissingPlacesWithoutDeletingThem() throws Exception {
        // A child keeps a school that later leaves the register.
        String childId = read(mvc.perform(post("/app/api/me/children").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new NewChildRequest("Kuba", "fox", MS_46))))).get("id").asText();
        try {
            SchoolImportService.Result r = schoolImport.apply(Map.of(SchoolKind.KINDERGARTEN, fixture("ms-update.csv")));
            assertThat(r.rows()).containsEntry(SchoolKind.KINDERGARTEN, 28);
            assertThat(r.inserted()).isZero();
            assertThat(r.updated()).isEqualTo(28);
            assertThat(r.deactivated()).isEqualTo(2);

            assertThat(schools.findById(MS_46).orElseThrow().isActive()).isFalse();
            assertThat(schools.findById(MS_16).orElseThrow().getName()).isEqualTo("16. MŠ Korandova");
            // Primary schools weren't part of this import and stay active.
            assertThat(schools.findById(ZS_PODMOSTNI).orElseThrow().isActive()).isTrue();

            JsonNode plzen = read(mvc.perform(get("/app/api/schools").param("cityId", "CZ0323-plzen")
                    .header("Authorization", bearer(token))));
            assertThat(plzen.findValuesAsText("id")).doesNotContain(MS_46).contains(MS_16);
            mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                    .andExpect(jsonPath("$.children[0].id").value(childId))
                    .andExpect(jsonPath("$.children[0].school.id").value(MS_46));
        } finally {
            importSchoolFixtures();
        }
        assertThat(schools.findById(MS_46).orElseThrow().isActive()).isTrue();
    }

    @Test
    void tooFewRowsOrABadHeaderAbortWithoutChanges() {
        long before = schools.count();
        var updatedAt = schools.findById(MS_37).orElseThrow().getUpdatedAt();

        // Fine primary schools + a broken kindergarten export: neither kind is applied.
        assertThatThrownBy(() -> schoolImport.apply(Map.of(SchoolKind.PRIMARY, fixture("zs.csv"),
                SchoolKind.KINDERGARTEN, fixture("ms-tiny.csv"))))
                .isInstanceOf(SchoolRegisterCsv.FormatException.class).hasMessageContaining("jen 3");
        assertThatThrownBy(() -> schoolImport.apply(Map.of(SchoolKind.KINDERGARTEN, "nope".getBytes())))
                .isInstanceOf(SchoolRegisterCsv.FormatException.class);

        assertThat(schools.count()).isEqualTo(before);
        assertThat(schools.findById(MS_37).orElseThrow().getUpdatedAt()).isEqualTo(updatedAt);
        assertThat(schools.findById(MS_46).orElseThrow().isActive()).isTrue();
    }

    @Test
    void adminRegisterImportRunsInTheBackground() throws Exception {
        when(registerClient.exportPlaces(SchoolKind.KINDERGARTEN)).thenReturn(fixture("ms.csv"));
        when(registerClient.exportPlaces(SchoolKind.PRIMARY)).thenReturn(fixture("zs.csv"));
        String jwt = bearer(adminJwt());

        JsonNode started = read(mvc.perform(post("/admin/api/family-app/schools/import").header("Authorization", jwt))
                .andExpect(status().isAccepted()));
        assertThat(started.get("source").asText()).isEqualTo("register");
        SchoolImport done = awaitImport(started.get("id").asText());
        assertThat(done.getStatus()).isEqualTo(SchoolImport.SUCCEEDED);
        assertThat(done.getKindergartens()).isEqualTo(30);
        assertThat(done.getPrimarySchools()).isEqualTo(20);
        assertThat(done.getDeactivated()).isZero();

        mvc.perform(get("/admin/api/family-app/schools/summary").header("Authorization", jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kindergartens").value(30))
                .andExpect(jsonPath("$.primarySchools").value(20))
                .andExpect(jsonPath("$.running").value(false))
                .andExpect(jsonPath("$.lastImport.status").value("succeeded"))
                .andExpect(jsonPath("$.lastSuccess.id").value(done.getId()));
    }

    @Test
    void failedDownloadIsRecordedAndChangesNothing() throws Exception {
        when(registerClient.exportPlaces(SchoolKind.KINDERGARTEN)).thenReturn(fixture("ms.csv"));
        when(registerClient.exportPlaces(SchoolKind.PRIMARY)).thenThrow(new IOException("HTTP 503"));

        String id = read(mvc.perform(post("/admin/api/family-app/schools/import")
                .header("Authorization", bearer(adminJwt()))).andExpect(status().isAccepted())).get("id").asText();
        SchoolImport done = awaitImport(id);
        assertThat(done.getStatus()).isEqualTo(SchoolImport.FAILED);
        assertThat(done.getMessage()).contains("HTTP 503");
    }

    @Test
    void adminUploadFallback() throws Exception {
        String jwt = bearer(adminJwt());
        mvc.perform(multipart("/admin/api/family-app/schools/import/upload")
                        .file(new MockMultipartFile("file", "zs.csv", "text/csv", fixture("zs.csv")))
                        .param("kind", "primary").header("Authorization", jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("succeeded"))
                .andExpect(jsonPath("$.source").value("upload"))
                .andExpect(jsonPath("$.primarySchools").value(20));

        mvc.perform(multipart("/admin/api/family-app/schools/import/upload")
                        .file(new MockMultipartFile("file", "ms.csv", "text/csv", fixture("ms-tiny.csv")))
                        .param("kind", "kindergarten").header("Authorization", jwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("IMPORT_FAILED"));
        mvc.perform(multipart("/admin/api/family-app/schools/import/upload")
                        .file(new MockMultipartFile("file", "x.csv", "text/csv", fixture("zs.csv")))
                        .param("kind", "high").header("Authorization", jwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_KIND"));
        // Family sessions never reach the admin.
        int status = mvc.perform(post("/admin/api/family-app/schools/import").header("Authorization", bearer(token)))
                .andReturn().getResponse().getStatus();
        assertThat(status).isIn(401, 403);
    }

    @Test
    void adminSearchIgnoresDiacriticsAndCountsChildren() throws Exception {
        mvc.perform(post("/app/api/me/children").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new NewChildRequest("Kuba", "fox", ZS_PODMOSTNI))));

        JsonNode found = read(mvc.perform(get("/admin/api/family-app/schools").param("q", "PODMOSTNI plzen")
                .header("Authorization", bearer(adminJwt()))).andExpect(status().isOk()));
        assertThat(found.get("total").asInt()).isEqualTo(1);
        JsonNode row = found.at("/items/0");
        assertThat(row.get("id").asText()).isEqualTo(ZS_PODMOSTNI);
        assertThat(row.get("kind").asText()).isEqualTo("primary");
        assertThat(row.get("childCount").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(row.get("district").asText()).isEqualTo("Plzeň-město");

        JsonNode hk = read(mvc.perform(get("/admin/api/family-app/schools").param("q", "hradec kralove")
                .param("pageSize", "2").header("Authorization", bearer(adminJwt()))));
        assertThat(hk.get("total").asInt()).isGreaterThan(2);
        assertThat(hk.get("items").size()).isEqualTo(2);
    }

    // --- app directory --------------------------------------------------------------

    @Test
    void citiesMatchAnyWordPrefixIgnoringCaseAndDiacritics() throws Exception {
        JsonNode plz = cities("plz");
        assertThat(plz.get(0).get("name").asText()).isEqualTo("Plzeň");
        assertThat(plz.get(0).get("id").asText()).isEqualTo("CZ0323-plzen");
        assertThat(plz.get(0).get("district").asText()).isEqualTo("Plzeň-město");
        assertThat(plz.get(0).get("schoolCount").asInt()).isGreaterThan(10);
        assertThat(plz.get(0).fieldNames()).toIterable().containsExactlyInAnyOrder("id", "name", "district", "schoolCount");

        assertThat(cities("hradec").findValuesAsText("name")).containsExactly("Hradec Králové");
        assertThat(cities("KRAL").findValuesAsText("name")).contains("Hradec Králové");
        assertThat(cities("hradec kr").findValuesAsText("name")).containsExactly("Hradec Králové");
        assertThat(cities("ralove").size()).isZero(); // prefix of a word, not a substring

        JsonNode praha = cities("praha");
        assertThat(praha.size()).isEqualTo(1);
        assertThat(praha.get(0).get("district").asText()).isEqualTo("Hlavní město Praha");

        // Same-named villages are told apart by district.
        JsonNode novaVes = cities("nova ves");
        assertThat(novaVes.size()).isEqualTo(3);
        assertThat(novaVes.findValuesAsText("district")).doesNotHaveDuplicates();

        JsonNode top = cities("");
        assertThat(top.size()).isLessThanOrEqualTo(20);
        assertThat(top.get(0).get("name").asText()).isEqualTo("Plzeň"); // most schools in the fixtures
    }

    @Test
    void schoolsOfACitySortedByNameWithBothKinds() throws Exception {
        JsonNode list = read(mvc.perform(get("/app/api/schools").param("cityId", "CZ0323-plzen")
                .header("Authorization", bearer(token))).andExpect(status().isOk()));
        assertThat(list.isArray()).isTrue();
        assertThat(list.findValuesAsText("kind")).contains("kindergarten", "primary");
        assertThat(list.get(0).fieldNames()).toIterable()
                .containsExactlyInAnyOrder("id", "kind", "name", "street", "city");
        List<String> names = list.findValuesAsText("name");
        java.text.Collator cs = java.text.Collator.getInstance(java.util.Locale.forLanguageTag("cs-CZ"));
        assertThat(names).isSortedAccordingTo(cs::compare);
        assertThat(list.findValuesAsText("city")).containsOnly("Plzeň");

        mvc.perform(get("/app/api/schools").param("cityId", "CZ9999-nowhere").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/app/api/cities").param("q", "plz")).andExpect(status().isUnauthorized());
    }

    private JsonNode cities(String q) throws Exception {
        return read(mvc.perform(get("/app/api/cities").param("q", q).header("Authorization", bearer(token)))
                .andExpect(status().isOk()));
    }

    private SchoolImport awaitImport(String id) throws InterruptedException {
        Instant until = Instant.now().plus(Duration.ofSeconds(20));
        while (Instant.now().isBefore(until)) {
            SchoolImport i = imports.findById(id).orElseThrow();
            if (!SchoolImport.RUNNING.equals(i.getStatus()) && !schoolImport.isRunning()) {
                return i;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Import " + id + " still running");
    }
}
