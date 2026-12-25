package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppHouseholdInviteRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** More adults in one household (docs/app-v2.md §3.9): invite, join (households merge), leave and remove. */
class HouseholdTest extends FamilyAppTestBase {

    @Autowired AppHouseholdInviteRepository invites;
    @Autowired AppFamilyRepository families;
    @Autowired WorkoutRepository workouts;

    private JsonNode me(String token) throws Exception {
        return read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token))).andExpect(status().isOk()));
    }

    private String invite(String token) throws Exception {
        JsonNode inv = read(mvc.perform(post("/app/api/me/household/invite").header("Authorization", bearer(token)))
                .andExpect(status().isCreated()));
        assertThat(Instant.parse(inv.get("expiresAt").asText()))
                .isBetween(Instant.now().plus(Duration.ofHours(23)), Instant.now().plus(Duration.ofHours(25)));
        return inv.get("code").asText();
    }

    private ResultActions join(String token, String code) throws Exception {
        return mvc.perform(post("/app/api/me/household/join").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("code", code))));
    }

    private ResultActions removeMember(String token, String parentId) throws Exception {
        return mvc.perform(delete("/app/api/me/household/members/" + parentId).header("Authorization", bearer(token)));
    }

    /** Imports one 30 min run yesterday morning for my adult profile; returns its id. */
    private String importRun(String token, String externalId, int hour) throws Exception {
        Instant start = Instant.now().minus(Duration.ofDays(1)).truncatedTo(java.time.temporal.ChronoUnit.DAYS)
                .plus(Duration.ofHours(hour));
        Map<String, Object> item = new HashMap<>();
        item.put("externalId", externalId);
        item.put("type", "run");
        item.put("startedAt", start.toString());
        item.put("endedAt", start.plus(Duration.ofMinutes(30)).toString());
        mvc.perform(post("/app/api/workouts/import").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("items", List.of(item)))))
                .andExpect(jsonPath("$.imported").value(1));
        return read(mvc.perform(get("/app/api/workouts").header("Authorization", bearer(token))))
                .at("/items/0/id").asText();
    }

    private List<String> ids(JsonNode list) {
        List<String> out = new ArrayList<>();
        list.forEach(x -> out.add(x.get("id").asText()));
        return out;
    }

    @Test
    void anotherAdultJoinsWithTheirHouseholdAndCanLeaveAgain() throws Exception {
        String mum = signIn(uniqueEmail());
        String mumAdult = createProfile(mum, "adult", "Máma", "owl", null);
        String kid = createProfile(mum, "kindergarten", "Kuba", "fox", MS_37);
        String sharedId = "HK-" + UUID.randomUUID(); // both phones somehow have the same Health record
        importRun(mum, sharedId, 6);
        JsonNode mumMe = me(mum);
        String home = mumMe.at("/family/id").asText();
        String mumId = mumMe.at("/parent/id").asText();

        String dad = signIn(uniqueEmail());
        String dadAdult = createProfile(dad, "adult", "Táta", "bear", null);
        String sister = createProfile(dad, "school", "Ema", "cat", ZS_PODMOSTNI);
        String dadRun = importRun(dad, sharedId, 6);
        String dadOld = me(dad).at("/family/id").asText();
        String dadId = me(dad).at("/parent/id").asText();

        // Wrong or reused codes: 404. Own household: 409.
        join(dad, "ABCDEF").andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("INVITE_NOT_FOUND"));
        join(mum, invite(mum)).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("ALREADY_MEMBER"));

        String code = invite(mum);
        String replaced = invite(mum); // a new invite replaces the old one
        join(dad, code).andExpect(status().isNotFound());
        JsonNode joined = read(join(dad, replaced.toLowerCase().substring(0, 3) + "-" + replaced.substring(3))
                .andExpect(status().isOk()));
        join(signIn(uniqueEmail()), replaced).andExpect(status().isNotFound()); // single use

        // Dad is in mum's household now, with his profiles, workouts and his old household gone.
        assertThat(joined.at("/family/id").asText()).isEqualTo(home);
        assertThat(ids(joined.get("profiles"))).containsExactlyInAnyOrder(mumAdult, kid, dadAdult, sister);
        assertThat(joined.get("members").size()).isEqualTo(2);
        assertThat(joined.at("/members/0/id").asText()).isEqualTo(mumId);
        assertThat(joined.at("/members/0/isMe").asBoolean()).isFalse();
        assertThat(joined.at("/members/1/isMe").asBoolean()).isTrue();
        assertThat(me(mum).get("members").size()).isEqualTo(2);
        assertThat(families.existsById(dadOld)).isFalse();
        assertThat(workouts.findById(dadRun).orElseThrow().getFamilyId()).isEqualTo(home);
        assertThat(workouts.findById(dadRun).orElseThrow().getExternalId()).isNull();
        assertThat(ids(read(mvc.perform(get("/app/api/workouts").header("Authorization", bearer(mum)))).get("items")))
                .contains(dadRun);
        // Each adult profile stays its parent's.
        mvc.perform(put("/app/api/me/profiles/" + dadAdult).header("Authorization", bearer(mum))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "kind", "adult", "nickname", "Taťka", "avatar", "bear"))))
                .andExpect(status().isForbidden());

        // A workout of both adults stays in the household when dad leaves; his own ones go with him.
        Map<String, Object> together = new HashMap<>();
        together.put("participantIds", List.of(mumAdult, dadAdult));
        together.put("type", "walk");
        Instant start = Instant.now().minus(Duration.ofHours(3));
        together.put("startedAt", start.toString());
        together.put("endedAt", start.plus(Duration.ofMinutes(40)).toString());
        String walk = read(mvc.perform(post("/app/api/workouts").header("Authorization", bearer(dad))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(together)))
                .andExpect(status().isCreated())).get("id").asText();

        // Someone else who has a household with another adult must leave it first.
        String other = signIn(uniqueEmail());
        createProfile(other, "adult", "Teta", "owl", null);
        join(dad, invite(other)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LEAVE_FIRST"));

        removeMember(other, dadId).andExpect(status().isNotFound()); // not their household
        removeMember(dad, dadId).andExpect(status().isNoContent());
        JsonNode dadAlone = me(dad);
        assertThat(dadAlone.at("/family/id").asText()).isNotEqualTo(home);
        assertThat(ids(dadAlone.get("profiles"))).containsExactly(dadAdult);
        assertThat(dadAlone.get("members").size()).isEqualTo(1);
        assertThat(workouts.findById(dadRun).orElseThrow().getFamilyId()).isEqualTo(dadAlone.at("/family/id").asText());
        assertThat(workouts.findById(walk).orElseThrow().getFamilyId()).isEqualTo(home);
        assertThat(ids(me(mum).get("profiles"))).containsExactlyInAnyOrder(mumAdult, kid, sister);

        // The last adult can't leave; an adult can remove another one.
        removeMember(mum, mumId).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("LAST_PARENT"));
        join(dad, invite(mum)).andExpect(status().isOk());
        removeMember(mum, dadId).andExpect(status().isNoContent());
        assertThat(me(mum).get("members").size()).isEqualTo(1);
    }

    @Test
    void expiredInvitesAndStoreSubscriptionsBlockJoining() throws Exception {
        String host = signIn(uniqueEmail());
        createProfile(host, "adult", "Máma", "owl", null);
        String guest = signIn(uniqueEmail());
        createProfile(guest, "adult", "Táta", "bear", null);

        String code = invite(host);
        var inv = invites.findByCode(code).orElseThrow();
        inv.setExpiresAt(Instant.now().minusSeconds(1));
        invites.save(inv);
        join(guest, code).andExpect(status().isNotFound());

        AppFamily guestFamily = families.findById(me(guest).at("/family/id").asText()).orElseThrow();
        guestFamily.setPremiumStoreUntil(Instant.now().plus(Duration.ofDays(20)));
        families.save(guestFamily);
        join(guest, invite(host)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ACTIVE_SUBSCRIPTION"));
    }
}
