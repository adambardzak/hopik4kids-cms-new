package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.domain.AppCrewMember;
import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import cz.hopik4kids.cms.familyapp.repository.AppCrewMemberRepository;
import cz.hopik4kids.cms.familyapp.repository.AppCrewRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.service.CrewCodes;
import cz.hopik4kids.cms.familyapp.service.CrewNames;
import cz.hopik4kids.cms.familyapp.service.CrewService;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Crews ("parta"): create, join, limits, leave and ownership, kick, code rotation, leaderboard, deletion, admin. */
class CrewTest extends FamilyAppTestBase {

    @Autowired AppCrewRepository crews;
    @Autowired AppCrewMemberRepository members;
    @Autowired AppFamilyRepository families;
    @Autowired PointsLedgerRepository ledger;

    private String familyId(String token) throws Exception {
        return read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))).at("/family/id").asText();
    }

    private ResultActions create(String token, String name) throws Exception {
        return mvc.perform(post("/app/api/crews").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("name", name))));
    }

    private ResultActions join(String token, String code) throws Exception {
        return mvc.perform(post("/app/api/crews/join").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("code", code))));
    }

    private ResultActions leave(String token, String crewId) throws Exception {
        return mvc.perform(post("/app/api/crews/" + crewId + "/leave").header("Authorization", bearer(token)));
    }

    private void addChild(String token, String nickname, String avatar) throws Exception {
        mvc.perform(post("/app/api/me/children").header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new NewChildRequest(nickname, avatar, null))))
                .andExpect(status().isCreated());
    }

    private void points(String familyId, PointsReason reason, int delta) {
        PointsLedgerEntry e = new PointsLedgerEntry();
        e.setFamilyId(familyId);
        e.setDelta(delta);
        e.setReason(reason);
        ledger.save(e);
    }

    @Test
    void createJoinAndSeeEachOther() throws Exception {
        String owner = signIn(uniqueEmail());
        addChild(owner, "Kuba", "fox");
        String friend = signIn(uniqueEmail());
        addChild(friend, "Ema", "owl");
        addChild(friend, "Ája", "cat");
        points(familyId(friend), PointsReason.CHALLENGE_COMPLETED, 40);
        points(familyId(friend), PointsReason.ADMIN_ADJUSTMENT, 500); // not challenge points → not counted

        mvc.perform(get("/app/api/crews/names").header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(30))
                .andExpect(jsonPath("$[0]").value("Rychlí ježci"));
        mvc.perform(get("/app/api/crews").header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        create(owner, "Kluci z Plzně").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREW_NAME"));

        JsonNode crew = read(create(owner, "Rychlí ježci").andExpect(status().isCreated()));
        assertThat(crew.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "id", "name", "inviteCode", "isOwner", "memberCount", "maxMembers", "members");
        assertThat(crew.get("isOwner").asBoolean()).isTrue();
        assertThat(crew.get("maxMembers").asInt()).isEqualTo(30);
        String code = crew.get("inviteCode").asText();
        assertThat(code).matches("^[A-HJKMNP-Z2-9]{6}$");
        String crewId = crew.get("id").asText();

        // Preview and join ignore case, spaces and dashes.
        String typed = " " + code.substring(0, 3).toLowerCase() + "-" + code.substring(3) + " ";
        mvc.perform(get("/app/api/crews/preview").param("code", typed).header("Authorization", bearer(friend)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Rychlí ježci"))
                .andExpect(jsonPath("$.memberCount").value(1))
                .andExpect(jsonPath("$.maxMembers").value(30));
        mvc.perform(get("/app/api/crews/preview").param("code", "ZZZZZZ").header("Authorization", bearer(friend)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("CREW_NOT_FOUND"));
        join(friend, "nope").andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("CREW_NOT_FOUND"));

        JsonNode joined = read(join(friend, typed).andExpect(status().isOk()));
        assertThat(joined.get("isOwner").asBoolean()).isFalse();
        assertThat(joined.get("memberCount").asInt()).isEqualTo(2);
        // Members by points: friend (40) first; children as nickname + avatar only.
        JsonNode first = joined.at("/members/0");
        assertThat(first.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "familyId", "isMe", "isOwner", "children", "points");
        assertThat(first.get("isMe").asBoolean()).isTrue();
        assertThat(first.get("points").asLong()).isEqualTo(40);
        assertThat(first.get("children").size()).isEqualTo(2);
        assertThat(first.at("/children/0").fieldNames()).toIterable().containsExactlyInAnyOrder("nickname", "avatar");
        assertThat(joined.at("/members/1/isOwner").asBoolean()).isTrue();
        assertThat(joined.at("/members/1/children/0/nickname").asText()).isEqualTo("Kuba");

        join(friend, code).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("ALREADY_IN_CREW"));

        mvc.perform(get("/app/api/crews").header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[0].id").value(crewId))
                .andExpect(jsonPath("$[0].memberCount").value(2));

        // Crew leaderboard: one entry per family, names from nicknames, no privacy threshold.
        JsonNode board = read(mvc.perform(get("/app/api/leaderboard").param("scope", "crew").param("crewId", crewId)
                .header("Authorization", bearer(owner))).andExpect(status().isOk()));
        assertThat(board.get("title").asText()).isEqualTo("Rychlí ježci");
        assertThat(board.get("entries").size()).isEqualTo(2);
        assertThat(board.at("/entries/0/name").asText()).isEqualTo("Ema, Ája");
        assertThat(board.at("/entries/0/score").asLong()).isEqualTo(40);
        assertThat(board.at("/entries/0/isMine").asBoolean()).isFalse();
        assertThat(board.at("/entries/1/isMine").asBoolean()).isTrue();
        assertThat(board.at("/entries/1/subtitle").isNull()).isTrue();

        String stranger = signIn(uniqueEmail());
        mvc.perform(get("/app/api/leaderboard").param("scope", "crew").param("crewId", crewId)
                .header("Authorization", bearer(stranger))).andExpect(status().isNotFound());
        mvc.perform(get("/app/api/leaderboard").param("scope", "crew").header("Authorization", bearer(stranger)))
                .andExpect(status().isNotFound());
        leave(stranger, crewId).andExpect(status().isNotFound());
    }

    @Test
    void aFamilyCanBeInFiveCrewsAtMost() throws Exception {
        String token = signIn(uniqueEmail());
        String other = signIn(uniqueEmail());
        String lastId = null;
        for (int i = 0; i < 5; i++) {
            lastId = read(create(token, CrewNames.ALL.get(i)).andExpect(status().isCreated())).get("id").asText();
        }
        create(token, "Odvážné sovy").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CREW_LIMIT"));
        String code = read(create(other, "Divocí vlci")).get("inviteCode").asText();
        join(token, code).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CREW_LIMIT"));

        JsonNode list = read(mvc.perform(get("/app/api/crews").header("Authorization", bearer(token))));
        assertThat(list.size()).isEqualTo(5);
        assertThat(list.get(4).get("id").asText()).isEqualTo(lastId); // newest joined last

        leave(token, lastId).andExpect(status().isNoContent());
        join(token, code).andExpect(status().isOk());
    }

    @Test
    void fullCrewRejectsJoins() throws Exception {
        String owner = signIn(uniqueEmail());
        JsonNode crew = read(create(owner, "Dupající sloni"));
        for (int i = 0; i < CrewService.MAX_MEMBERS - 1; i++) {
            AppFamily f = families.save(new AppFamily());
            AppCrewMember m = new AppCrewMember();
            m.setCrewId(crew.get("id").asText());
            m.setFamilyId(f.getId());
            members.save(m);
        }
        join(signIn(uniqueEmail()), crew.get("inviteCode").asText())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CREW_FULL"));
        // Members without children render with an empty list.
        mvc.perform(get("/app/api/crews").header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[0].memberCount").value(30))
                .andExpect(jsonPath("$[0].members[29].children.length()").value(0));
    }

    @Test
    void ownershipPassesToTheLongestStandingMemberAndTheLastOneOutDeletesTheCrew() throws Exception {
        String owner = signIn(uniqueEmail());
        String second = signIn(uniqueEmail());
        String third = signIn(uniqueEmail());
        JsonNode crew = read(create(owner, "Silní tygři"));
        String crewId = crew.get("id").asText();
        join(second, crew.get("inviteCode").asText()).andExpect(status().isOk());
        join(third, crew.get("inviteCode").asText()).andExpect(status().isOk());

        leave(owner, crewId).andExpect(status().isNoContent());
        assertThat(crews.findById(crewId).orElseThrow().getOwnerFamilyId()).isEqualTo(familyId(second));
        mvc.perform(get("/app/api/crews").header("Authorization", bearer(second)))
                .andExpect(jsonPath("$[0].isOwner").value(true))
                .andExpect(jsonPath("$[0].memberCount").value(2));

        leave(second, crewId).andExpect(status().isNoContent());
        assertThat(crews.findById(crewId).orElseThrow().getOwnerFamilyId()).isEqualTo(familyId(third));
        leave(third, crewId).andExpect(status().isNoContent());
        assertThat(crews.existsById(crewId)).isFalse();
    }

    @Test
    void onlyTheOwnerKicksAndRotatesTheCode() throws Exception {
        String owner = signIn(uniqueEmail());
        String member = signIn(uniqueEmail());
        JsonNode crew = read(create(owner, "Pilné včelky"));
        String crewId = crew.get("id").asText();
        String oldCode = crew.get("inviteCode").asText();
        join(member, oldCode).andExpect(status().isOk());
        String memberId = familyId(member);
        String ownerId = familyId(owner);

        mvc.perform(delete("/app/api/crews/" + crewId + "/members/" + ownerId).header("Authorization", bearer(member)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("NOT_CREW_OWNER"));
        mvc.perform(post("/app/api/crews/" + crewId + "/invite-code").header("Authorization", bearer(member)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("NOT_CREW_OWNER"));
        mvc.perform(delete("/app/api/crews/" + crewId + "/members/" + ownerId).header("Authorization", bearer(owner)))
                .andExpect(status().isBadRequest());

        String newCode = read(mvc.perform(post("/app/api/crews/" + crewId + "/invite-code")
                .header("Authorization", bearer(owner))).andExpect(status().isOk())).get("inviteCode").asText();
        assertThat(newCode).isNotEqualTo(oldCode).matches("^[A-HJKMNP-Z2-9]{6}$");
        String latecomer = signIn(uniqueEmail());
        join(latecomer, oldCode).andExpect(status().isNotFound());

        mvc.perform(delete("/app/api/crews/" + crewId + "/members/" + memberId).header("Authorization", bearer(owner)))
                .andExpect(status().isNoContent());
        assertThat(members.findByCrewIdAndFamilyId(crewId, memberId)).isEmpty();
        mvc.perform(delete("/app/api/crews/" + crewId + "/members/" + memberId).header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound());
    }

    @Test
    void codeLookupsAreRateLimitedPerFamily() throws Exception {
        String token = signIn(uniqueEmail());
        int last = 0;
        for (int i = 0; i < 11; i++) {
            ResultActions r = i % 2 == 0
                    ? mvc.perform(get("/app/api/crews/preview").param("code", "ZZZZZZ").header("Authorization", bearer(token)))
                    : join(token, "ZZZZZZ");
            last = r.andReturn().getResponse().getStatus();
        }
        assertThat(last).isEqualTo(429);
        // Another family isn't affected.
        mvc.perform(get("/app/api/crews/preview").param("code", "ZZZZZZ").header("Authorization", bearer(signIn(uniqueEmail()))))
                .andExpect(status().isNotFound());
        assertThat(CrewCodes.normalize("ab c-d2")).isNull(); // 5 characters
        assertThat(CrewCodes.normalize("ab-cd 23")).isEqualTo("ABCD23");
        assertThat(CrewCodes.normalize("abcd10")).isNull(); // 1 and 0 are not in the alphabet
    }

    @Test
    void deletingAnAccountLeavesEveryCrew() throws Exception {
        String owner = signIn(uniqueEmail());
        String member = signIn(uniqueEmail());
        JsonNode a = read(create(owner, "Hraví tučňáci"));
        JsonNode b = read(create(owner, "Klidné želvy"));
        join(member, a.get("inviteCode").asText()).andExpect(status().isOk());
        String ownerId = familyId(owner);

        mvc.perform(delete("/app/api/me").header("Authorization", bearer(owner))).andExpect(status().isNoContent());

        assertThat(families.existsById(ownerId)).isFalse();
        assertThat(crews.findById(a.get("id").asText()).orElseThrow().getOwnerFamilyId()).isEqualTo(familyId(member));
        assertThat(crews.existsById(b.get("id").asText())).isFalse(); // the owner was alone there
        mvc.perform(get("/app/api/crews").header("Authorization", bearer(member)))
                .andExpect(jsonPath("$[0].memberCount").value(1))
                .andExpect(jsonPath("$[0].isOwner").value(true));
    }

    @Test
    void adminListsDetailsRemovesMembersAndDeletesCrews() throws Exception {
        String owner = signIn(uniqueEmail());
        addChild(owner, "Kuba", "fox");
        String member = signIn(uniqueEmail());
        JsonNode crew = read(create(owner, "Lesní skřítci"));
        String crewId = crew.get("id").asText();
        join(member, crew.get("inviteCode").asText());
        String ownerId = familyId(owner);
        String memberId = familyId(member);
        String jwt = bearer(adminJwt());
        JsonNode statsBefore = read(mvc.perform(get("/admin/api/family-app/stats").header("Authorization", jwt)));
        assertThat(statsBefore.get("crewsTotal").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(statsBefore.get("familiesInCrews").asLong()).isGreaterThanOrEqualTo(2);

        JsonNode list = read(mvc.perform(get("/admin/api/family-app/crews").header("Authorization", jwt))
                .andExpect(status().isOk()));
        assertThat(list.get("items").findValuesAsText("id")).contains(crewId);
        mvc.perform(get("/admin/api/family-app/crews/" + crewId).header("Authorization", jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Lesní skřítci"))
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[?(@.familyId == '" + ownerId + "')].isOwner").value(true))
                .andExpect(jsonPath("$.members[?(@.familyId == '" + ownerId + "')].children[0].nickname").value("Kuba"));
        mvc.perform(get("/admin/api/family-app/families/" + ownerId).header("Authorization", jwt))
                .andExpect(jsonPath("$.crews[0].id").value(crewId))
                .andExpect(jsonPath("$.crews[0].isOwner").value(true))
                .andExpect(jsonPath("$.crews[0].memberCount").value(2));

        // Removing the owner passes ownership like leaving does.
        mvc.perform(delete("/admin/api/family-app/crews/" + crewId + "/members/" + ownerId).header("Authorization", jwt))
                .andExpect(status().isNoContent());
        assertThat(crews.findById(crewId).orElseThrow().getOwnerFamilyId()).isEqualTo(memberId);

        mvc.perform(delete("/admin/api/family-app/crews/" + crewId).header("Authorization", jwt))
                .andExpect(status().isNoContent());
        assertThat(crews.existsById(crewId)).isFalse();
        assertThat(members.findByFamilyIdOrderByCreatedAtAscIdAsc(memberId)).isEmpty();
        mvc.perform(get("/admin/api/family-app/crews/" + crewId).header("Authorization", jwt))
                .andExpect(status().isNotFound());
        int familyStatus = mvc.perform(get("/admin/api/family-app/crews").header("Authorization", bearer(member)))
                .andReturn().getResponse().getStatus();
        assertThat(familyStatus).isIn(401, 403);
    }
}
