package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.domain.AppCrewMember;
import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.repository.AppCrewMemberRepository;
import cz.hopik4kids.cms.familyapp.repository.AppCrewRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.service.CrewCodes;
import cz.hopik4kids.cms.familyapp.service.CrewNames;
import cz.hopik4kids.cms.familyapp.service.CrewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Crews ("parta") with profiles as members (docs/app-v2.md): create, join, limits per profile, leave and ownership,
 * kick, code rotation, leaderboard by points and XP, the v1 fallback without profileId, deletion, admin.
 */
class CrewTest extends FamilyAppTestBase {

    @Autowired AppCrewRepository crews;
    @Autowired AppCrewMemberRepository members;
    @Autowired AppFamilyRepository families;
    @Autowired AppProfileRepository profiles;
    @Autowired PointsLedgerRepository ledger;

    /** A household with one child profile: {token, profileId}. */
    private String[] household(String nickname, String avatar) throws Exception {
        String token = signIn(uniqueEmail());
        return new String[]{token, createProfile(token, "kindergarten", nickname, avatar, null)};
    }

    private String familyId(String token) throws Exception {
        return read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))).at("/family/id").asText();
    }

    private ResultActions create(String token, String profileId, String name) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("profileId", profileId);
        return mvc.perform(post("/app/api/crews").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions join(String token, String profileId, String code) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("code", code);
        body.put("profileId", profileId);
        return mvc.perform(post("/app/api/crews/join").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions leave(String token, String profileId, String crewId) throws Exception {
        return mvc.perform(post("/app/api/crews/" + crewId + "/leave").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("profileId", profileId))));
    }

    private JsonNode list(String token, String profileId) throws Exception {
        return read(mvc.perform(get("/app/api/crews").param("profileId", profileId).header("Authorization", bearer(token)))
                .andExpect(status().isOk()));
    }

    private void points(String profileId, PointsReason reason, int delta) {
        PointsLedgerEntry e = new PointsLedgerEntry();
        e.setProfileId(profileId);
        e.setDelta(delta);
        e.setReason(reason);
        ledger.save(e);
    }

    @Test
    void createJoinAndSeeEachOther() throws Exception {
        String[] owner = household("Kuba", "fox");
        String[] friend = household("Ema", "owl");
        String aja = createProfile(friend[0], "school", "Ája", "cat", null);
        points(friend[1], PointsReason.CHALLENGE_COMPLETED, 40);
        points(friend[1], PointsReason.ADMIN_ADJUSTMENT, 500); // not challenge points → not counted

        mvc.perform(get("/app/api/crews/names").header("Authorization", bearer(owner[0])))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(30))
                .andExpect(jsonPath("$[0]").value("Rychlí ježci"));
        assertThat(list(owner[0], owner[1]).size()).isZero();
        create(owner[0], owner[1], "Kluci z Plzně").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREW_NAME"));
        create(owner[0], friend[1], "Rychlí ježci").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PROFILE_NOT_FOUND"));

        JsonNode crew = read(create(owner[0], owner[1], "Rychlí ježci").andExpect(status().isCreated()));
        assertThat(crew.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "id", "name", "inviteCode", "isOwner", "memberCount", "maxMembers", "members");
        assertThat(crew.get("isOwner").asBoolean()).isTrue();
        assertThat(crew.get("maxMembers").asInt()).isEqualTo(30);
        String code = crew.get("inviteCode").asText();
        assertThat(code).matches("^[A-HJKMNP-Z2-9]{6}$");
        String crewId = crew.get("id").asText();

        // Preview and join ignore case, spaces and dashes.
        String typed = " " + code.substring(0, 3).toLowerCase() + "-" + code.substring(3) + " ";
        mvc.perform(get("/app/api/crews/preview").param("code", typed).header("Authorization", bearer(friend[0])))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Rychlí ježci"))
                .andExpect(jsonPath("$.memberCount").value(1))
                .andExpect(jsonPath("$.maxMembers").value(30));
        mvc.perform(get("/app/api/crews/preview").param("code", "ZZZZZZ").header("Authorization", bearer(friend[0])))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("CREW_NOT_FOUND"));
        join(friend[0], friend[1], "nope").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("CREW_NOT_FOUND"));

        JsonNode joined = read(join(friend[0], friend[1], typed).andExpect(status().isOk()));
        assertThat(joined.get("isOwner").asBoolean()).isFalse();
        assertThat(joined.get("memberCount").asInt()).isEqualTo(2);
        // A second profile of the same household joins on its own.
        join(friend[0], aja, code).andExpect(status().isOk()).andExpect(jsonPath("$.memberCount").value(3));
        join(friend[0], friend[1], code).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_IN_CREW"));

        // Members by points: Ema (40) first; profiles show nickname, avatar and kind only.
        JsonNode members = list(owner[0], owner[1]).at("/0/members");
        JsonNode first = members.get(0);
        assertThat(first.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "profileId", "nickname", "avatar", "kind", "isMine", "isOwner", "points", "xpThisMonth");
        assertThat(first.get("profileId").asText()).isEqualTo(friend[1]);
        assertThat(first.get("isMine").asBoolean()).isFalse();
        assertThat(first.get("points").asLong()).isEqualTo(40);
        assertThat(first.get("kind").asText()).isEqualTo("kindergarten");
        boolean ownerMine = false;
        for (JsonNode m : members) {
            if (m.get("profileId").asText().equals(owner[1])) {
                ownerMine = m.get("isMine").asBoolean() && m.get("isOwner").asBoolean();
            }
        }
        assertThat(ownerMine).isTrue();

        // Crew leaderboard: one entry per profile, names = nicknames, no privacy threshold.
        JsonNode board = read(mvc.perform(get("/app/api/leaderboard").param("scope", "crew").param("crewId", crewId)
                .header("Authorization", bearer(owner[0]))).andExpect(status().isOk()));
        assertThat(board.get("title").asText()).isEqualTo("Rychlí ježci");
        assertThat(board.get("entries").size()).isEqualTo(3);
        assertThat(board.at("/entries/0/name").asText()).isEqualTo("Ema");
        assertThat(board.at("/entries/0/score").asLong()).isEqualTo(40);
        assertThat(board.at("/entries/0/isMine").asBoolean()).isFalse();
        JsonNode xp = read(mvc.perform(get("/app/api/leaderboard").param("scope", "crew").param("crewId", crewId)
                .param("metric", "xp").header("Authorization", bearer(friend[0]))).andExpect(status().isOk()));
        assertThat(xp.get("entries").size()).isEqualTo(3);
        assertThat(xp.at("/entries/0/score").asLong()).isZero();

        String[] stranger = household("Cizí", "cat");
        mvc.perform(get("/app/api/leaderboard").param("scope", "crew").param("crewId", crewId)
                .header("Authorization", bearer(stranger[0]))).andExpect(status().isNotFound());
        mvc.perform(get("/app/api/leaderboard").param("scope", "crew").header("Authorization", bearer(stranger[0])))
                .andExpect(status().isNotFound());
        leave(stranger[0], stranger[1], crewId).andExpect(status().isNotFound());
    }

    @Test
    void withoutProfileIdTheOldestChildIsUsed() throws Exception {
        String token = signIn(uniqueEmail());
        String adult = createProfile(token, "adult", "Máma", "bear", null);
        String child = createProfile(token, "kindergarten", "Kuba", "fox", null);
        // v1 body (no profileId): the oldest child profile, not the adult.
        JsonNode crew = read(mvc.perform(post("/app/api/crews").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Rychlí ježci\"}")).andExpect(status().isCreated()));
        assertThat(crew.at("/members/0/profileId").asText()).isEqualTo(child);
        mvc.perform(get("/app/api/crews").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.length()").value(1));
        assertThat(list(token, adult).size()).isZero();

        String empty = signIn(uniqueEmail());
        mvc.perform(get("/app/api/crews").header("Authorization", bearer(empty)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post("/app/api/crews").header("Authorization", bearer(empty))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Rychlí ježci\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("PROFILE_REQUIRED"));
    }

    @Test
    void aProfileCanBeInFiveCrewsAtMost() throws Exception {
        String[] me = household("Kuba", "fox");
        String[] other = household("Ema", "owl");
        String lastId = null;
        for (int i = 0; i < 5; i++) {
            lastId = read(create(me[0], me[1], CrewNames.ALL.get(i)).andExpect(status().isCreated())).get("id").asText();
        }
        create(me[0], me[1], "Odvážné sovy").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CREW_LIMIT"));
        String code = read(create(other[0], other[1], "Divocí vlci")).get("inviteCode").asText();
        join(me[0], me[1], code).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CREW_LIMIT"));
        // The limit is per profile: a sibling can still join.
        String sibling = createProfile(me[0], "school", "Ája", "cat", null);
        join(me[0], sibling, code).andExpect(status().isOk());

        JsonNode list = list(me[0], me[1]);
        assertThat(list.size()).isEqualTo(5);
        assertThat(list.get(4).get("id").asText()).isEqualTo(lastId); // newest joined last

        leave(me[0], me[1], lastId).andExpect(status().isNoContent());
        join(me[0], me[1], code).andExpect(status().isOk());
    }

    @Test
    void fullCrewRejectsJoins() throws Exception {
        String[] owner = household("Kuba", "fox");
        JsonNode crew = read(create(owner[0], owner[1], "Dupající sloni"));
        for (int i = 0; i < CrewService.MAX_MEMBERS - 1; i++) {
            AppFamily f = families.save(new AppFamily());
            AppProfile p = new AppProfile();
            p.setFamilyId(f.getId());
            p.setKind(ProfileKind.KINDERGARTEN);
            p.setNickname("Dítě " + i);
            p.setAvatar("fox");
            p = profiles.save(p);
            AppCrewMember m = new AppCrewMember();
            m.setCrewId(crew.get("id").asText());
            m.setProfileId(p.getId());
            members.save(m);
        }
        String[] late = household("Pozdě", "owl");
        join(late[0], late[1], crew.get("inviteCode").asText())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CREW_FULL"));
        assertThat(list(owner[0], owner[1]).at("/0/memberCount").asInt()).isEqualTo(30);
    }

    @Test
    void ownershipPassesToTheLongestStandingMemberAndTheLastOneOutDeletesTheCrew() throws Exception {
        String[] owner = household("A", "fox");
        String[] second = household("B", "fox");
        String[] third = household("C", "fox");
        JsonNode crew = read(create(owner[0], owner[1], "Silní tygři"));
        String crewId = crew.get("id").asText();
        join(second[0], second[1], crew.get("inviteCode").asText()).andExpect(status().isOk());
        join(third[0], third[1], crew.get("inviteCode").asText()).andExpect(status().isOk());

        leave(owner[0], owner[1], crewId).andExpect(status().isNoContent());
        assertThat(crews.findById(crewId).orElseThrow().getOwnerProfileId()).isEqualTo(second[1]);
        JsonNode l = list(second[0], second[1]);
        assertThat(l.at("/0/isOwner").asBoolean()).isTrue();
        assertThat(l.at("/0/memberCount").asInt()).isEqualTo(2);

        leave(second[0], second[1], crewId).andExpect(status().isNoContent());
        assertThat(crews.findById(crewId).orElseThrow().getOwnerProfileId()).isEqualTo(third[1]);
        leave(third[0], third[1], crewId).andExpect(status().isNoContent());
        assertThat(crews.existsById(crewId)).isFalse();
    }

    @Test
    void onlyTheOwnerKicksAndRotatesTheCode() throws Exception {
        String[] owner = household("A", "fox");
        String[] member = household("B", "fox");
        JsonNode crew = read(create(owner[0], owner[1], "Pilné včelky"));
        String crewId = crew.get("id").asText();
        String oldCode = crew.get("inviteCode").asText();
        join(member[0], member[1], oldCode).andExpect(status().isOk());

        mvc.perform(delete("/app/api/crews/" + crewId + "/members/" + owner[1]).header("Authorization", bearer(member[0])))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("NOT_CREW_OWNER"));
        mvc.perform(post("/app/api/crews/" + crewId + "/invite-code").header("Authorization", bearer(member[0])))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("NOT_CREW_OWNER"));
        mvc.perform(delete("/app/api/crews/" + crewId + "/members/" + owner[1]).header("Authorization", bearer(owner[0])))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("CANNOT_REMOVE_SELF"));

        String newCode = read(mvc.perform(post("/app/api/crews/" + crewId + "/invite-code")
                .header("Authorization", bearer(owner[0]))).andExpect(status().isOk())).get("inviteCode").asText();
        assertThat(newCode).isNotEqualTo(oldCode).matches("^[A-HJKMNP-Z2-9]{6}$");
        String[] latecomer = household("C", "fox");
        join(latecomer[0], latecomer[1], oldCode).andExpect(status().isNotFound());

        mvc.perform(delete("/app/api/crews/" + crewId + "/members/" + member[1]).header("Authorization", bearer(owner[0])))
                .andExpect(status().isNoContent());
        assertThat(members.findByCrewIdAndProfileId(crewId, member[1])).isEmpty();
        mvc.perform(delete("/app/api/crews/" + crewId + "/members/" + member[1]).header("Authorization", bearer(owner[0])))
                .andExpect(status().isNotFound());
    }

    @Test
    void codeLookupsAreRateLimitedPerFamily() throws Exception {
        String[] me = household("A", "fox");
        int last = 0;
        for (int i = 0; i < 11; i++) {
            ResultActions r = i % 2 == 0
                    ? mvc.perform(get("/app/api/crews/preview").param("code", "ZZZZZZ").header("Authorization", bearer(me[0])))
                    : join(me[0], me[1], "ZZZZZZ");
            last = r.andReturn().getResponse().getStatus();
        }
        assertThat(last).isEqualTo(429);
        // Another household isn't affected.
        mvc.perform(get("/app/api/crews/preview").param("code", "ZZZZZZ").header("Authorization", bearer(signIn(uniqueEmail()))))
                .andExpect(status().isNotFound());
        assertThat(CrewCodes.normalize("ab c-d2")).isNull(); // 5 characters
        assertThat(CrewCodes.normalize("ab-cd 23")).isEqualTo("ABCD23");
        assertThat(CrewCodes.normalize("abcd10")).isNull(); // 1 and 0 are not in the alphabet
    }

    @Test
    void deletingAProfileOrAnAccountLeavesEveryCrew() throws Exception {
        String[] owner = household("A", "fox");
        String[] member = household("B", "fox");
        JsonNode a = read(create(owner[0], owner[1], "Hraví tučňáci"));
        JsonNode b = read(create(owner[0], owner[1], "Klidné želvy"));
        join(member[0], member[1], a.get("inviteCode").asText()).andExpect(status().isOk());
        String ownerFamily = familyId(owner[0]);

        mvc.perform(delete("/app/api/me").header("Authorization", bearer(owner[0]))).andExpect(status().isNoContent());

        assertThat(families.existsById(ownerFamily)).isFalse();
        assertThat(crews.findById(a.get("id").asText()).orElseThrow().getOwnerProfileId()).isEqualTo(member[1]);
        assertThat(crews.existsById(b.get("id").asText())).isFalse(); // the owner was alone there
        JsonNode l = list(member[0], member[1]);
        assertThat(l.at("/0/memberCount").asInt()).isEqualTo(1);
        assertThat(l.at("/0/isOwner").asBoolean()).isTrue();

        // Deleting a profile works the same way.
        String sibling = createProfile(member[0], "school", "Ája", "cat", null);
        join(member[0], sibling, a.get("inviteCode").asText()).andExpect(status().isOk());
        mvc.perform(delete("/app/api/me/profiles/" + member[1]).header("Authorization", bearer(member[0])))
                .andExpect(status().isNoContent());
        assertThat(crews.findById(a.get("id").asText()).orElseThrow().getOwnerProfileId()).isEqualTo(sibling);
    }

    @Test
    void adminListsDetailsRemovesMembersAndDeletesCrews() throws Exception {
        String[] owner = household("Kuba", "fox");
        String[] member = household("Ema", "owl");
        JsonNode crew = read(create(owner[0], owner[1], "Lesní skřítci"));
        String crewId = crew.get("id").asText();
        join(member[0], member[1], crew.get("inviteCode").asText());
        String ownerFamily = familyId(owner[0]);
        String jwt = bearer(adminJwt());
        JsonNode statsBefore = read(mvc.perform(get("/admin/api/family-app/stats").header("Authorization", jwt)));
        assertThat(statsBefore.get("crewsTotal").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(statsBefore.get("profilesInCrews").asLong()).isGreaterThanOrEqualTo(2);

        JsonNode list = read(mvc.perform(get("/admin/api/family-app/crews").header("Authorization", jwt))
                .andExpect(status().isOk()));
        assertThat(list.get("items").findValuesAsText("id")).contains(crewId);
        mvc.perform(get("/admin/api/family-app/crews/" + crewId).header("Authorization", jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Lesní skřítci"))
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[?(@.profileId == '" + owner[1] + "')].isOwner").value(true))
                .andExpect(jsonPath("$.members[?(@.profileId == '" + owner[1] + "')].nickname").value("Kuba"))
                .andExpect(jsonPath("$.members[?(@.profileId == '" + owner[1] + "')].familyId").value(ownerFamily));
        mvc.perform(get("/admin/api/family-app/families/" + ownerFamily).header("Authorization", jwt))
                .andExpect(jsonPath("$.crews[0].id").value(crewId))
                .andExpect(jsonPath("$.crews[0].isOwner").value(true))
                .andExpect(jsonPath("$.crews[0].profileNickname").value("Kuba"))
                .andExpect(jsonPath("$.crews[0].memberCount").value(2));

        // Removing the owner passes ownership like leaving does.
        mvc.perform(delete("/admin/api/family-app/crews/" + crewId + "/members/" + owner[1]).header("Authorization", jwt))
                .andExpect(status().isNoContent());
        assertThat(crews.findById(crewId).orElseThrow().getOwnerProfileId()).isEqualTo(member[1]);

        mvc.perform(delete("/admin/api/family-app/crews/" + crewId).header("Authorization", jwt))
                .andExpect(status().isNoContent());
        assertThat(crews.existsById(crewId)).isFalse();
        assertThat(members.findByProfileIdOrderByCreatedAtAscIdAsc(member[1])).isEmpty();
        mvc.perform(get("/admin/api/family-app/crews/" + crewId).header("Authorization", jwt))
                .andExpect(status().isNotFound());
        int familyStatus = mvc.perform(get("/admin/api/family-app/crews").header("Authorization", bearer(member[0])))
                .andReturn().getResponse().getStatus();
        assertThat(familyStatus).isIn(401, 403);
    }
}
