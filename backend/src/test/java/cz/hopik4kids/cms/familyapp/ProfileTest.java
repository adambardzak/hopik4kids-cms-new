package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.Reward;
import cz.hopik4kids.cms.familyapp.domain.RewardStatus;
import cz.hopik4kids.cms.familyapp.domain.RewardType;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.EnumSet;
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

/**
 * Profiles (docs/app-v2.md §1, §4): CRUD, one adult per parent, last-profile guard, schools by kind, points,
 * challenges and rewards per profile with the v1 fallback, audiences, the wardrobe.
 */
class ProfileTest extends ChallengeTestSupport {

    @Autowired AppProfileRepository profiles;
    @Autowired PointsLedgerRepository ledger;
    @Autowired RewardRepository rewards;

    private ResultActions createRaw(String token, String kind, String nickname, String schoolId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("kind", kind);
        body.put("nickname", nickname);
        body.put("avatar", "fox");
        body.put("schoolId", schoolId);
        return mvc.perform(post("/app/api/me/profiles").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions update(String token, String id, String kind, String nickname, String schoolId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("kind", kind);
        body.put("nickname", nickname);
        body.put("avatar", "owl");
        body.put("schoolId", schoolId);
        return mvc.perform(put("/app/api/me/profiles/" + id).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private void grant(String profileId, int points) {
        PointsLedgerEntry e = new PointsLedgerEntry();
        e.setProfileId(profileId);
        e.setDelta(points);
        e.setReason(PointsReason.ADMIN_ADJUSTMENT);
        ledger.save(e);
    }

    @Test
    void profilesCrudWithOneAdultPerParentAndSchoolsOfTheRightKind() throws Exception {
        String email = uniqueEmail();
        String token = signIn(email);
        mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.profiles.length()").value(0))
                .andExpect(jsonPath("$.children.length()").value(0));

        JsonNode adult = read(createRaw(token, "adult", "  Máma ", null).andExpect(status().isCreated()));
        assertThat(adult.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "kind", "nickname", "avatar",
                "isMine", "schoolId", "school", "xp", "level", "nextLevelXp", "outfit");
        assertThat(adult.get("kind").asText()).isEqualTo("adult");
        assertThat(adult.get("nickname").asText()).isEqualTo("Máma");
        assertThat(adult.get("isMine").asBoolean()).isTrue();
        assertThat(adult.get("level").asInt()).isEqualTo(1);
        assertThat(adult.get("nextLevelXp").asInt()).isEqualTo(50);
        assertThat(adult.get("outfit").size()).isZero();
        createRaw(token, "adult", "Zase já", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADULT_PROFILE_EXISTS"));
        createRaw(token, "adult", "Se školou", MS_37).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_SCHOOL"));

        // Children: school optional, but of the right kind.
        JsonNode kg = read(createRaw(token, "kindergarten", "Kuba", MS_37).andExpect(status().isCreated()));
        assertThat(kg.at("/school/kind").asText()).isEqualTo("kindergarten");
        assertThat(kg.get("isMine").asBoolean()).isFalse();
        createRaw(token, "kindergarten", "Ema", ZS_PODMOSTNI).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_SCHOOL"));
        createRaw(token, "school", "Ema", MS_37).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_SCHOOL"));
        JsonNode sch = read(createRaw(token, "school", "Ema", null).andExpect(status().isCreated()));
        assertThat(sch.get("schoolId").isNull()).isTrue();
        createRaw(token, "teen", "X", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_KIND"));
        createRaw(token, "school", "x".repeat(25), null).andExpect(jsonPath("$.error.code").value("INVALID_NICKNAME"));

        // Updates: kindergarten ↔ school is fine, adult ↔ child is not.
        update(token, sch.get("id").asText(), "school", "Emička", ZS_PODMOSTNI).andExpect(status().isOk())
                .andExpect(jsonPath("$.school.kind").value("primary"));
        update(token, kg.get("id").asText(), "school", "Kuba", ZS_PODMOSTNI).andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("school"));
        update(token, kg.get("id").asText(), "adult", "Kuba", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("KIND_CHANGE_NOT_ALLOWED"));
        update(token, adult.get("id").asText(), "kindergarten", "Máma", null)
                .andExpect(jsonPath("$.error.code").value("KIND_CHANGE_NOT_ALLOWED"));

        // /me: profiles plus the v1 children (child profiles in the old shape).
        mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.profiles.length()").value(3))
                .andExpect(jsonPath("$.profiles[0].kind").value("adult"))
                .andExpect(jsonPath("$.children.length()").value(2))
                .andExpect(jsonPath("$.children[0].nickname").value("Kuba"))
                .andExpect(jsonPath("$.family.childIds.length()").value(2));

        // Another household can't touch these profiles (404, no ownership oracle).
        String other = signIn(uniqueEmail());
        update(other, adult.get("id").asText(), "adult", "Hack", null).andExpect(status().isNotFound());
        mvc.perform(delete("/app/api/me/profiles/" + kg.get("id").asText()).header("Authorization", bearer(other)))
                .andExpect(status().isNotFound());

        // Delete, but never the last one.
        mvc.perform(delete("/app/api/me/profiles/" + kg.get("id").asText()).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/app/api/me/profiles/" + sch.get("id").asText()).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/app/api/me/profiles/" + adult.get("id").asText()).header("Authorization", bearer(token)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("LAST_PROFILE"));
        assertThat(profiles.existsById(adult.get("id").asText())).isTrue();
    }

    @Test
    void anotherParentsAdultProfileIsTheirs() throws Exception {
        String token = signIn(uniqueEmail());
        String mine = createProfile(token, "adult", "Máma", "bear", null);
        createProfile(token, "kindergarten", "Kuba", "fox", null);
        // A second parent in the same household (as if invited): own adult profile, can't touch the first one.
        var first = profiles.findById(mine).orElseThrow();
        var parent2 = new cz.hopik4kids.cms.familyapp.domain.AppParent();
        parent2.setFamilyId(first.getFamilyId());
        parent2.setEmail(uniqueEmail());
        parentRepo.save(parent2);
        String token2 = signIn(parent2.getEmail());
        createProfile(token2, "adult", "Táta", "bear", null);
        update(token2, mine, "adult", "Hack", null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("NOT_MY_PROFILE"));
        mvc.perform(delete("/app/api/me/profiles/" + mine).header("Authorization", bearer(token2)))
                .andExpect(status().isForbidden());
        JsonNode me2 = read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token2))));
        assertThat(me2.get("profiles").size()).isEqualTo(3);
        assertThat(me2.get("profiles").findValuesAsText("isMine")).containsExactly("false", "false", "true");
    }

    @Autowired cz.hopik4kids.cms.familyapp.repository.AppParentRepository parentRepo;

    @Test
    void pointsChallengesAndRewardsArePerProfileWithTheV1Fallback() throws Exception {
        String token = signInAdult(uniqueEmail());
        String adult = firstProfileId(token);
        String older = createProfile(token, "kindergarten", "Kuba", "fox", null);
        String younger = createProfile(token, "school", "Ema", "owl", null);
        Challenge manual = challenge(ChallengeType.MANUAL, GoalKind.MANUAL, null, null, null, 30);
        Challenge adultsOnly = challenge(ChallengeType.MANUAL, GoalKind.MANUAL, null, null, null, 20);
        adultsOnly.setAudiences(EnumSet.of(ProfileKind.ADULT));
        challenges.save(adultsOnly);

        // Without profileId: the oldest child (Kuba) — what the app in the stores does today.
        mvc.perform(post("/app/api/challenges/" + manual.getId() + "/complete").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.profileId").value(older));
        mvc.perform(get("/app/api/points").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.balance").value(30));
        mvc.perform(get("/app/api/points").param("profileId", younger).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.balance").value(0));
        mvc.perform(post("/app/api/challenges/" + manual.getId() + "/complete").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"profileId\":\"" + younger + "\"}"))
                .andExpect(jsonPath("$.status").value("completed"));
        mvc.perform(get("/app/api/points/ledger").param("profileId", younger).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$[0].profileId").value(younger))
                .andExpect(jsonPath("$[0].delta").value(30));
        // Audience: a child doesn't see or complete the adults' challenge.
        mvc.perform(get("/app/api/challenges").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$[?(@.id == '" + adultsOnly.getId() + "')]").isEmpty());
        mvc.perform(post("/app/api/challenges/" + adultsOnly.getId() + "/complete").header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/app/api/challenges/" + adultsOnly.getId() + "/complete").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"profileId\":\"" + adult + "\"}"))
                .andExpect(status().isOk());
        // XP: +50 per completed challenge.
        JsonNode me = read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token))));
        for (JsonNode p : me.get("profiles")) {
            assertThat(p.get("xp").asInt()).as(p.get("nickname").asText()).isEqualTo(50);
            assertThat(p.get("level").asInt()).isEqualTo(2);
        }

        // Rewards: paid from the chosen profile's points.
        Reward r = new Reward();
        r.setType(RewardType.PHYSICAL);
        r.setTitle("Ponožky");
        r.setPricePoints(25);
        r.setStatus(RewardStatus.PUBLISHED);
        r = rewards.save(r);
        mvc.perform(post("/app/api/rewards/" + r.getId() + "/redeem").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"profileId\":\"" + adult + "\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("INSUFFICIENT_POINTS"));
        mvc.perform(post("/app/api/rewards/" + r.getId() + "/redeem").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"profileId\":\"" + younger + "\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.profileId").value(younger));
        mvc.perform(post("/app/api/rewards/" + r.getId() + "/redeem").header("Authorization", bearer(token)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.profileId").value(older)); // fallback
        mvc.perform(get("/app/api/points").param("profileId", younger).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.balance").value(5));
        mvc.perform(get("/app/api/redemptions").param("profileId", younger).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/app/api/redemptions").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].profileId").value(older));

        // Another household's profile is 404, never used.
        String other = signIn(uniqueEmail());
        String foreign = createProfile(other, "kindergarten", "Cizí", "cat", null);
        mvc.perform(get("/app/api/points").param("profileId", foreign).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("PROFILE_NOT_FOUND"));
        // No profile at all: reads are empty, writes ask for a profile.
        String empty = signIn(uniqueEmail());
        mvc.perform(get("/app/api/points").header("Authorization", bearer(empty)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(0));
        mvc.perform(get("/app/api/points/ledger").header("Authorization", bearer(empty)))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post("/app/api/challenges/" + manual.getId() + "/complete").header("Authorization", bearer(empty)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("PROFILE_REQUIRED"));
    }

    @Test
    void stepsFromThePhoneCountForThePhoneOwnersAdultProfileOnly() throws Exception {
        Challenge steps = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 1_000, null, null, 10);
        String token = signIn(uniqueEmail());
        String child = createProfile(token, "kindergarten", "Kuba", "fox", null);
        upload(token, List.of(day(today, 5_000, 0))).andExpect(status().isNoContent());
        mvc.perform(get("/app/api/challenges/" + steps.getId() + "/progress").param("profileId", child)
                .header("Authorization", bearer(token))).andExpect(jsonPath("$.current").value(0));
        // Once the parent has a profile, the stored totals count for it on the next upload.
        String adult = createProfile(token, "adult", "Táta", "bear", null);
        upload(token, List.of(day(today, 6_000, 0))).andExpect(status().isNoContent());
        mvc.perform(get("/app/api/challenges/" + steps.getId() + "/progress").param("profileId", adult)
                .header("Authorization", bearer(token))).andExpect(jsonPath("$.status").value("completed"));
        mvc.perform(get("/app/api/challenges/" + steps.getId() + "/progress").param("profileId", child)
                .header("Authorization", bearer(token))).andExpect(jsonPath("$.current").value(0));
    }

    @Test
    void wardrobeAndOutfitOnlyWithUnlockedItems() throws Exception {
        String token = signIn(uniqueEmail());
        String id = createProfile(token, "kindergarten", "Kuba", "fox", null);
        JsonNode wardrobe = read(mvc.perform(get("/app/api/wardrobe").header("Authorization", bearer(token)))
                .andExpect(status().isOk()));
        assertThat(wardrobe.get("items").findValuesAsText("key")).contains("color-sun", "cap-red", "crown");
        assertThat(wardrobe.at("/items/0").fieldNames()).toIterable()
                .containsExactlyInAnyOrder("key", "slot", "name", "unlockLevel");
        assertThat(wardrobe.at("/items/0/unlockLevel").asInt()).isEqualTo(1);
        assertThat(wardrobe.at("/items/0/slot").asText()).isEqualTo("color");

        String url = "/app/api/me/profiles/" + id + "/outfit";
        mvc.perform(put(url).header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slot\":\"color\",\"itemKey\":\"color-sky\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.outfit.color").value("color-sky"));
        mvc.perform(put(url).header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slot\":\"hat\",\"itemKey\":\"cap-red\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ITEM_LOCKED"));
        mvc.perform(put(url).header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slot\":\"hat\",\"itemKey\":\"color-sun\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_ITEM"));

        // Level 2 (50 XP) unlocks the red cap.
        Challenge manual = challenge(ChallengeType.MANUAL, GoalKind.MANUAL, null, null, null, 5);
        mvc.perform(post("/app/api/challenges/" + manual.getId() + "/complete").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        mvc.perform(put(url).header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slot\":\"hat\",\"itemKey\":\"cap-red\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.outfit.hat").value("cap-red"))
                .andExpect(jsonPath("$.outfit.color").value("color-sky"))
                .andExpect(jsonPath("$.level").value(2));
        mvc.perform(put(url).header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slot\":\"color\",\"itemKey\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.outfit.color").doesNotExist());

        // Admin "Šatník": a new item, then deactivated (the app no longer offers it).
        String jwt = bearer(adminJwt());
        String key = "cap-blue-" + System.nanoTime();
        JsonNode created = read(mvc.perform(post("/admin/api/family-app/wardrobe").header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"" + key + "\",\"slot\":\"hat\",\"name\":\"Modrá kšiltovka\",\"unlockLevel\":2}"))
                .andExpect(status().isCreated()));
        mvc.perform(post("/admin/api/family-app/wardrobe").header("Authorization", jwt).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"" + key + "\",\"slot\":\"hat\",\"name\":\"X\",\"unlockLevel\":2}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/admin/api/family-app/wardrobe").header("Authorization", jwt).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"Bad Key\",\"slot\":\"hat\",\"name\":\"X\",\"unlockLevel\":2}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(url).header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slot\":\"hat\",\"itemKey\":\"" + key + "\"}"))
                .andExpect(status().isOk());
        mvc.perform(put("/admin/api/family-app/wardrobe/" + created.get("id").asText()).header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"slot\":\"hat\",\"name\":\"Modrá kšiltovka\",\"unlockLevel\":2,\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.key").value(key));
        assertThat(read(mvc.perform(get("/app/api/wardrobe").header("Authorization", bearer(token))))
                .get("items").findValuesAsText("key")).doesNotContain(key);
        mvc.perform(get("/admin/api/family-app/wardrobe").header("Authorization", jwt))
                .andExpect(jsonPath("$[?(@.key == '" + key + "')].active").value(false));
    }

    @Test
    void adminChallengeAudiencesAndWorkoutTypes() throws Exception {
        String jwt = bearer(adminJwt());
        Map<String, Object> body = new HashMap<>();
        body.put("type", "workout_distance");
        body.put("goalKind", "total");
        body.put("title", "100 km na kole");
        body.put("target", 100_000);
        body.put("startsOn", today.toString());
        body.put("endsOn", today.plusDays(6).toString());
        body.put("points", 50);
        body.put("audiences", List.of("adult", "school"));
        body.put("workoutTypes", List.of("ride"));
        mvc.perform(post("/admin/api/family-app/challenges").header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("workout_distance"))
                .andExpect(jsonPath("$.audiences.length()").value(2))
                .andExpect(jsonPath("$.audiences[0]").value("adult"))
                .andExpect(jsonPath("$.workoutTypes[0]").value("ride"));
        body.put("audiences", List.of());
        mvc.perform(post("/admin/api/family-app/challenges").header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_AUDIENCES"));
        body.put("audiences", List.of("adult"));
        body.put("type", "steps");
        mvc.perform(post("/admin/api/family-app/challenges").header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_WORKOUT_TYPES"));
        body.remove("workoutTypes");
        body.remove("audiences");
        mvc.perform(post("/admin/api/family-app/challenges").header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.audiences.length()").value(3))
                .andExpect(jsonPath("$.workoutTypes").isEmpty());
    }
}
