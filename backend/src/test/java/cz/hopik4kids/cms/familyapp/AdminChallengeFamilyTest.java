package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.usersrbac.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admin "Výzvy" and "Rodiny", plus the location-in-use 409. */
class AdminChallengeFamilyTest extends ChallengeTestSupport {

    @Autowired AuditLogRepository auditLog;
    @Autowired PointsLedgerRepository ledger;
    @Autowired AppFamilyRepository families;

    private Map<String, Object> challengeBody() {
        Map<String, Object> m = new HashMap<>();
        m.put("type", "steps");
        m.put("title", "10 000 kroků 3× za týden");
        m.put("description", "Choďte spolu.");
        m.put("goalKind", "daily");
        m.put("dailyTarget", 10_000);
        m.put("requiredDays", 3);
        m.put("startsOn", today.toString());
        m.put("endsOn", today.plusDays(6).toString());
        m.put("points", 60);
        return m;
    }

    private org.springframework.test.web.servlet.ResultActions send(String method, String url, Object body) throws Exception {
        var req = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            default -> throw new IllegalArgumentException(method);
        };
        return mvc.perform(req.header("Authorization", bearer(adminJwt())).contentType(MediaType.APPLICATION_JSON)
                .content(body == null ? "" : json.writeValueAsString(body)));
    }

    @Test
    void challengeLifecycleAndValidation() throws Exception {
        long auditBefore = auditLog.count();

        Map<String, Object> bad = challengeBody();
        bad.put("goalKind", "total");
        send("POST", "/admin/api/family-app/challenges", bad).andExpect(status().isBadRequest());
        bad = challengeBody();
        bad.put("requiredDays", 8);
        send("POST", "/admin/api/family-app/challenges", bad).andExpect(jsonPath("$.error.code").value("INVALID_REQUIREDDAYS"));
        bad = challengeBody();
        bad.put("endsOn", today.minusDays(1).toString());
        send("POST", "/admin/api/family-app/challenges", bad).andExpect(jsonPath("$.error.code").value("INVALID_DATES"));
        bad = challengeBody();
        bad.put("type", "manual");
        send("POST", "/admin/api/family-app/challenges", bad).andExpect(jsonPath("$.error.code").value("INVALID_GOAL"));

        JsonNode created = read(send("POST", "/admin/api/family-app/challenges", challengeBody())
                .andExpect(status().isCreated()));
        String id = created.get("id").asText();
        assertThat(created.get("status").asText()).isEqualTo("draft");
        assertThat(created.get("syncGraceUntil").asText()).isNotBlank();

        Map<String, Object> edit = challengeBody();
        edit.put("points", 70);
        send("PUT", "/admin/api/family-app/challenges/" + id, edit).andExpect(jsonPath("$.points").value(70));

        send("POST", "/admin/api/family-app/challenges/" + id + "/publish", null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("published"));
        send("PUT", "/admin/api/family-app/challenges/" + id, edit).andExpect(status().isConflict());

        // Stats: one family joined and completed.
        String token = signIn(uniqueEmail());
        upload(token, List.of(day(today, 10_000, 0))).andExpect(status().isNoContent());
        mvc.perform(get("/admin/api/family-app/challenges/" + id).header("Authorization", bearer(adminJwt())))
                .andExpect(jsonPath("$.joinedFamilies").value(1))
                .andExpect(jsonPath("$.completedFamilies").value(0));

        send("POST", "/admin/api/family-app/challenges/" + id + "/archive", null)
                .andExpect(jsonPath("$.status").value("archived"));
        mvc.perform(get("/app/api/challenges/" + id).header("Authorization", bearer(token))).andExpect(status().isOk());

        // create, update, publish, archive
        assertThat(auditLog.count() - auditBefore).isEqualTo(4);
    }

    @Test
    void familySearchDetailAdjustAndDelete() throws Exception {
        String email = uniqueEmail();
        String token = signIn(email);
        Location kg = kindergarten(true);
        var cls = kgClass(kg, "Berušky", true);
        mvc.perform(post("/app/api/me/children").header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new NewChildRequest("Kuba", "fox", kg.getId(), cls.getId()))));
        challenge(ChallengeType.STEPS, GoalKind.TOTAL, 1_000, null, null, 25);
        upload(token, List.of(day(today, 2_000, 0)));

        String jwt = bearer(adminJwt());
        JsonNode found = read(mvc.perform(get("/admin/api/family-app/families")
                .param("email", email.substring(6, 20).toUpperCase()).header("Authorization", jwt)));
        assertThat(found.get("total").asInt()).isEqualTo(1);
        String familyId = found.at("/items/0/id").asText();
        assertThat(found.at("/items/0/parentEmails/0").asText()).isEqualTo(email);
        assertThat(found.at("/items/0/balance").asLong()).isEqualTo(25);

        mvc.perform(get("/admin/api/family-app/families/" + familyId).header("Authorization", jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parents[0].email").value(email))
                .andExpect(jsonPath("$.children[0].className").value("Berušky"))
                .andExpect(jsonPath("$.children[0].kindergartenName").value(kg.getName()))
                .andExpect(jsonPath("$.points.balance").value(25))
                .andExpect(jsonPath("$.ledger[0].challengeTitle").isString())
                .andExpect(jsonPath("$.progress[0].status").value("completed"));

        long auditBefore = auditLog.count();
        send("POST", "/admin/api/family-app/families/" + familyId + "/points", Map.of("delta", -30, "note", "oprava"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("NEGATIVE_BALANCE"));
        send("POST", "/admin/api/family-app/families/" + familyId + "/points", Map.of("delta", 15))
                .andExpect(jsonPath("$.error.code").value("MISSING_NOTE"));
        send("POST", "/admin/api/family-app/families/" + familyId + "/points", Map.of("delta", 15, "note", "Bonus za akci"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reason").value("admin_adjustment"));

        String ownerId = users.findByEmail("owner@hopik4kids.cz").orElseThrow().getId();
        var adj = ledger.findByFamilyIdOrderByCreatedAtDesc(familyId).get(0);
        assertThat(adj.getCreatedBy()).isEqualTo(ownerId);
        assertThat(adj.getDelta()).isEqualTo(15);
        mvc.perform(get("/app/api/points").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.balance").value(40))
                .andExpect(jsonPath("$.totalEarned").value(40))
                .andExpect(jsonPath("$.earnedToday").value(25));

        mvc.perform(delete("/admin/api/family-app/families/" + familyId).header("Authorization", jwt))
                .andExpect(status().isNoContent());
        assertThat(families.existsById(familyId)).isFalse();
        assertThat(ledger.findByFamilyIdOrderByCreatedAtDesc(familyId)).isEmpty();
        mvc.perform(get("/app/api/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
        assertThat(auditLog.count() - auditBefore).isEqualTo(2); // adjust + delete
    }

    @Test
    void deletingALocationWithClassesIs409() throws Exception {
        Location kg = kindergarten(true);
        kgClass(kg, "Berušky", true);
        mvc.perform(delete("/admin/api/locations/" + kg.getId()).header("Authorization", bearer(adminJwt())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LOCATION_IN_USE"))
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("třídy")));
        assertThat(locations.existsById(kg.getId())).isTrue();

        Location empty = kindergarten(false);
        mvc.perform(delete("/admin/api/locations/" + empty.getId()).header("Authorization", bearer(adminJwt())))
                .andExpect(status().isNoContent());
    }
}
