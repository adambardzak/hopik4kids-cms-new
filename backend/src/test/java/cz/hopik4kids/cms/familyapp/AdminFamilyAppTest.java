package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.usersrbac.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admin "Školky a třídy": toggle a kindergarten, class CRUD, audit on writes. */
class AdminFamilyAppTest extends FamilyAppTestBase {

    @Autowired AuditLogRepository auditLog;

    @Test
    void enableKindergartenAndManageClasses() throws Exception {
        Location kg = kindergarten(false);
        String jwt = bearer(adminJwt());
        long auditBefore = auditLog.count();

        mvc.perform(put("/admin/api/family-app/kindergartens/" + kg.getId()).header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"inFamilyApp\":true,\"city\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("MISSING_CITY"));
        mvc.perform(put("/admin/api/family-app/kindergartens/" + kg.getId()).header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"inFamilyApp\":true,\"city\":\"Plzeň\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.inFamilyApp").value(true));

        JsonNode cls = read(mvc.perform(post("/admin/api/family-app/kindergartens/" + kg.getId() + "/classes")
                        .header("Authorization", jwt).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Berušky\"}"))
                .andExpect(status().isCreated()));
        String classId = cls.get("id").asText();
        mvc.perform(post("/admin/api/family-app/kindergartens/" + kg.getId() + "/classes")
                        .header("Authorization", jwt).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"berušky\"}"))
                .andExpect(status().isConflict());
        mvc.perform(put("/admin/api/family-app/classes/" + classId).header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Beruška\",\"active\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Beruška"));

        // A class with children can only be hidden.
        String token = signIn(uniqueEmail());
        mvc.perform(post("/app/api/me/children").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new NewChildRequest("Kuba", "fox", kg.getId(), classId))))
                .andExpect(status().isCreated());
        mvc.perform(delete("/admin/api/family-app/classes/" + classId).header("Authorization", jwt))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CLASS_IN_USE"));

        String emptyId = read(mvc.perform(post("/admin/api/family-app/kindergartens/" + kg.getId() + "/classes")
                .header("Authorization", jwt).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Sovičky\"}")))
                .get("id").asText();
        mvc.perform(delete("/admin/api/family-app/classes/" + emptyId).header("Authorization", jwt))
                .andExpect(status().isNoContent());

        // kindergarten x2 (one failed, not audited), create x2, update, delete
        assertThat(auditLog.count() - auditBefore).isEqualTo(5);
    }
}
