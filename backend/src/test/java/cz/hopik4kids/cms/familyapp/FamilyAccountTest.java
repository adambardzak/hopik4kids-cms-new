package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.familyapp.domain.KindergartenClass;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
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
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /app/api/me, children (incl. ownership), directory, leaderboard opt-in, push tokens, account deletion. */
class FamilyAccountTest extends FamilyAppTestBase {

    @Autowired AppChildRepository children;
    @Autowired AppParentRepository parents;
    @Autowired AppFamilyRepository families;
    @Autowired AppSessionRepository sessions;
    @Autowired AppPushTokenRepository pushTokens;

    Location kg;
    KindergartenClass berusky;
    String token;

    @BeforeEach
    void setUp() throws Exception {
        kg = kindergarten(true);
        berusky = kgClass(kg, "Berušky", true);
        token = signIn(uniqueEmail());
    }

    private ResultActions addChild(String tok, NewChildRequest req) throws Exception {
        return mvc.perform(post("/app/api/me/children").header("Authorization", bearer(tok))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(req)));
    }

    // --- children ---------------------------------------------------------------

    @Test
    void addChildReturnsMobileShapeAndShowsInMe() throws Exception {
        JsonNode child = read(addChild(token, new NewChildRequest("  Kuba  ", "fox", kg.getId(), berusky.getId()))
                .andExpect(status().isCreated()));
        assertThat(child.get("nickname").asText()).isEqualTo("Kuba");
        assertThat(child.get("avatar").asText()).isEqualTo("fox");
        assertThat(child.get("kindergartenId").asText()).isEqualTo(kg.getId());
        assertThat(child.get("classId").asText()).isEqualTo(berusky.getId());
        assertThat(child.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("id", "familyId", "nickname", "avatar", "kindergartenId", "classId");

        mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.children[0].id").value(child.get("id").asText()))
                .andExpect(jsonPath("$.family.childIds[0]").value(child.get("id").asText()));
    }

    @Test
    void nicknameIsLimitedTo24Chars() throws Exception {
        addChild(token, new NewChildRequest("x".repeat(25), "fox", kg.getId(), berusky.getId()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_NICKNAME"));
        addChild(token, new NewChildRequest("   ", "fox", kg.getId(), berusky.getId()))
                .andExpect(status().isBadRequest());
        addChild(token, new NewChildRequest("x".repeat(24), "fox", kg.getId(), berusky.getId()))
                .andExpect(status().isCreated());
    }

    @Test
    void classMustBeActiveAndInAnAppKindergarten() throws Exception {
        Location hidden = kindergarten(false);
        KindergartenClass hiddenClass = kgClass(hidden, "Žabičky", true);
        KindergartenClass inactive = kgClass(kg, "Sovičky", false);
        Location other = kindergarten(true);

        addChild(token, new NewChildRequest("Kuba", "fox", hidden.getId(), hiddenClass.getId()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_CLASS"));
        addChild(token, new NewChildRequest("Kuba", "fox", kg.getId(), inactive.getId()))
                .andExpect(status().isBadRequest());
        addChild(token, new NewChildRequest("Kuba", "fox", other.getId(), berusky.getId()))
                .andExpect(status().isBadRequest());
        addChild(token, new NewChildRequest("Kuba", "fox", kg.getId(), "no-such-class"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cannotRemoveAnotherFamilysChild() throws Exception {
        String otherToken = signIn(uniqueEmail());
        String childId = read(addChild(otherToken, new NewChildRequest("Ema", "owl", kg.getId(), berusky.getId())))
                .get("id").asText();

        mvc.perform(delete("/app/api/me/children/" + childId).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        assertThat(children.existsById(childId)).isTrue();

        mvc.perform(delete("/app/api/me/children/" + childId).header("Authorization", bearer(otherToken)))
                .andExpect(status().isNoContent());
        assertThat(children.existsById(childId)).isFalse();
    }

    // --- directory ----------------------------------------------------------------

    @Test
    void directoryListsOnlyAppKindergartensAndActiveClasses() throws Exception {
        Location hidden = kindergarten(false);
        kgClass(kg, "Sovičky", false);

        JsonNode list = read(mvc.perform(get("/app/api/kindergartens").header("Authorization", bearer(token)))
                .andExpect(status().isOk()));
        assertThat(list.isArray()).isTrue();
        assertThat(list.findValuesAsText("id")).contains(kg.getId()).doesNotContain(hidden.getId());
        JsonNode first = list.get(0);
        assertThat(first.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "name", "city");

        mvc.perform(get("/app/api/kindergartens/" + kg.getId() + "/classes").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Berušky"))
                .andExpect(jsonPath("$[0].kindergartenId").value(kg.getId()));

        mvc.perform(get("/app/api/kindergartens/" + hidden.getId() + "/classes").header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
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
        String childId = read(addChild(token, new NewChildRequest("Kuba", "fox", kg.getId(), berusky.getId())))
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
