package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.AppPushTokenRepository;
import cz.hopik4kids.cms.familyapp.repository.AppSessionRepository;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.familyapp.web.dto.PushTokenRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /app/api/me, children with schools (incl. ownership), leaderboard opt-in, push tokens, account deletion. */
class FamilyAccountTest extends FamilyAppTestBase {

    @Autowired AppProfileRepository children;
    @Autowired AppParentRepository parents;
    @Autowired AppFamilyRepository families;
    @Autowired AppSessionRepository sessions;
    @Autowired AppPushTokenRepository pushTokens;

    @Autowired JdbcTemplate jdbc;

    String token;

    @BeforeEach
    void setUp() throws Exception {
        token = signIn(uniqueEmail());
    }

    private ResultActions addChild(String tok, NewChildRequest req) throws Exception {
        return mvc.perform(post("/app/api/me/children").header("Authorization", bearer(tok))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(req)));
    }

    private ResultActions updateChild(String tok, String id, NewChildRequest req) throws Exception {
        return mvc.perform(put("/app/api/me/children/" + id).header("Authorization", bearer(tok))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(req)));
    }

    // --- children ---------------------------------------------------------------

    @Test
    void addChildWithSchoolReturnsMobileShapeAndShowsInMe() throws Exception {
        JsonNode child = read(addChild(token, new NewChildRequest("  Kuba  ", "fox", MS_37))
                .andExpect(status().isCreated()));
        assertThat(child.get("nickname").asText()).isEqualTo("Kuba");
        assertThat(child.get("avatar").asText()).isEqualTo("fox");
        assertThat(child.get("schoolId").asText()).isEqualTo(MS_37);
        assertThat(child.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("id", "familyId", "nickname", "avatar", "schoolId", "school");
        JsonNode school = child.get("school");
        assertThat(school.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("id", "kind", "name", "street", "city");
        assertThat(school.get("id").asText()).isEqualTo(MS_37);
        assertThat(school.get("kind").asText()).isEqualTo("kindergarten");
        assertThat(school.get("name").asText()).isEqualTo("37. mateřská škola"); // "\t\n" stripped
        assertThat(school.get("street").asText()).isEqualTo("Barvínková 403/18");
        assertThat(school.get("city").asText()).isEqualTo("Plzeň");

        mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.children[0].id").value(child.get("id").asText()))
                .andExpect(jsonPath("$.children[0].school.name").value("37. mateřská škola"))
                .andExpect(jsonPath("$.family.childIds[0]").value(child.get("id").asText()));
    }

    @Test
    void childWithoutSchool() throws Exception {
        JsonNode child = read(addChild(token, new NewChildRequest("Ema", "owl", null)).andExpect(status().isCreated()));
        assertThat(child.get("schoolId").isNull()).isTrue();
        assertThat(child.get("school").isNull()).isTrue();
        mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.children[0].school").isEmpty());
    }

    @Test
    void updateChildChangesSchoolAndClearsIt() throws Exception {
        String id = read(addChild(token, new NewChildRequest("Kuba", "fox", MS_37))).get("id").asText();

        JsonNode moved = read(updateChild(token, id, new NewChildRequest("Kubík", "bear", ZS_PODMOSTNI))
                .andExpect(status().isOk()));
        assertThat(moved.get("nickname").asText()).isEqualTo("Kubík");
        assertThat(moved.get("avatar").asText()).isEqualTo("bear");
        assertThat(moved.at("/school/kind").asText()).isEqualTo("primary");
        assertThat(children.findById(id).orElseThrow().getSchoolId()).isEqualTo(ZS_PODMOSTNI);

        JsonNode none = read(updateChild(token, id, new NewChildRequest("Kubík", "bear", null)).andExpect(status().isOk()));
        assertThat(none.get("school").isNull()).isTrue();
        assertThat(children.findById(id).orElseThrow().getSchoolId()).isNull();

        updateChild(token, id, new NewChildRequest("", "bear", null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_NICKNAME"));
    }

    @Test
    void nicknameIsLimitedTo24Chars() throws Exception {
        addChild(token, new NewChildRequest("x".repeat(25), "fox", MS_37))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_NICKNAME"));
        addChild(token, new NewChildRequest("   ", "fox", MS_37))
                .andExpect(status().isBadRequest());
        addChild(token, new NewChildRequest("x".repeat(24), "fox", MS_37))
                .andExpect(status().isCreated());
    }

    @Test
    void schoolMustExistAndBeActiveUnlessTheChildAlreadyHasIt() throws Exception {
        addChild(token, new NewChildRequest("Kuba", "fox", "no-such-school"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_SCHOOL"));

        String id = read(addChild(token, new NewChildRequest("Kuba", "fox", MS_46))).get("id").asText();
        jdbc.update("update school set active = false where id = ?", MS_46);
        try {
            addChild(token, new NewChildRequest("Ema", "owl", MS_46))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_SCHOOL"));
            // A school that left the register stays with the child who has it.
            updateChild(token, id, new NewChildRequest("Kubík", "fox", MS_46)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.school.id").value(MS_46));
        } finally {
            jdbc.update("update school set active = true where id = ?", MS_46);
        }
    }

    @Test
    void cannotChangeOrRemoveAnotherFamilysChild() throws Exception {
        String otherToken = signIn(uniqueEmail());
        String childId = read(addChild(otherToken, new NewChildRequest("Ema", "owl", MS_37))).get("id").asText();

        updateChild(token, childId, new NewChildRequest("Hacker", "fox", null)).andExpect(status().isNotFound());
        assertThat(children.findById(childId).orElseThrow().getNickname()).isEqualTo("Ema");
        mvc.perform(delete("/app/api/me/children/" + childId).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        assertThat(children.existsById(childId)).isTrue();

        mvc.perform(delete("/app/api/me/children/" + childId).header("Authorization", bearer(otherToken)))
                .andExpect(status().isNoContent());
        assertThat(children.existsById(childId)).isFalse();
    }

    // --- leaderboard opt-in -----------------------------------------------------------

    @Test
    void leaderboardOptIn() throws Exception {
        mvc.perform(put("/app/api/me/leaderboard").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("optIn", true, "publicNickname", " Rychlíci "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leaderboardOptIn").value(true))
                .andExpect(jsonPath("$.publicNickname").value("Rychlíci"));

        mvc.perform(put("/app/api/me/leaderboard").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optIn\":false,\"publicNickname\":\"Rychlíci\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leaderboardOptIn").value(false))
                .andExpect(jsonPath("$.publicNickname").isEmpty());
    }

    // --- push tokens ------------------------------------------------------------------

    @Test
    void pushTokenIsUpserted() throws Exception {
        String expo = "ExponentPushToken[" + java.util.UUID.randomUUID() + "]";
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/app/api/push-tokens").header("Authorization", bearer(token))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(new PushTokenRequest(expo, "ios"))))
                    .andExpect(status().isNoContent());
        }
        // Same device, another account: the token moves over.
        String otherToken = signIn(uniqueEmail());
        mvc.perform(post("/app/api/push-tokens").header("Authorization", bearer(otherToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new PushTokenRequest(expo, "android"))))
                .andExpect(status().isNoContent());

        var stored = pushTokens.findByToken(expo).orElseThrow();
        assertThat(pushTokens.findAll().stream().filter(t -> t.getToken().equals(expo))).hasSize(1);
        assertThat(stored.getPlatform()).isEqualTo("android");

        mvc.perform(post("/app/api/push-tokens").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new PushTokenRequest(expo, "windows"))))
                .andExpect(status().isBadRequest());
    }

    // --- account deletion -------------------------------------------------------------

    @Test
    void deleteAccountRemovesEverything() throws Exception {
        JsonNode me = read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token))));
        String parentId = me.at("/parent/id").asText();
        String familyId = me.at("/family/id").asText();
        String childId = read(addChild(token, new NewChildRequest("Kuba", "fox", MS_37)))
                .get("id").asText();
        mvc.perform(post("/app/api/push-tokens").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new PushTokenRequest("ExponentPushToken[del-" + parentId + "]", "ios"))));

        mvc.perform(delete("/app/api/me").header("Authorization", bearer(token))).andExpect(status().isNoContent());

        assertThat(parents.existsById(parentId)).isFalse();
        assertThat(families.existsById(familyId)).isFalse();
        assertThat(children.existsById(childId)).isFalse();
        assertThat(sessions.findAll()).noneMatch(s -> s.getParentId().equals(parentId));
        assertThat(pushTokens.findAll()).noneMatch(t -> t.getParentId().equals(parentId));
        mvc.perform(get("/app/api/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
    }
}
