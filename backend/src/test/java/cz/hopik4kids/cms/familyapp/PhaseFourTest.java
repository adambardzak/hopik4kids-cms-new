package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.domain.ProgressStatus;
import cz.hopik4kids.cms.familyapp.domain.Reward;
import cz.hopik4kids.cms.familyapp.domain.RewardStatus;
import cz.hopik4kids.cms.familyapp.domain.RewardType;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.usersrbac.domain.AuditLog;
import cz.hopik4kids.cms.usersrbac.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Leaderboard against the DB, archive rule, admin stats, and the admin API gaps. */
class PhaseFourTest extends ChallengeTestSupport {

    @Autowired ChallengeProgressRepository progress;
    @Autowired AuditLogRepository auditLog;
    @Autowired RewardRepository rewards;

    private String familyId(String token) throws Exception {
        return read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))).at("/family/id").asText();
    }

    /** Child profiles are active through workouts and manual challenges (docs/app-v2.md §1). */
    private void completeManual(String token, Challenge c) throws Exception {
        mvc.perform(post("/app/api/challenges/" + c.getId() + "/complete").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    private JsonNode board(String token, String scope) throws Exception {
        return read(mvc.perform(get("/app/api/leaderboard").param("scope", scope)
                .header("Authorization", bearer(token))).andExpect(status().isOk()));
    }

    private JsonNode boardEntry(String token, String scope, String id) throws Exception {
        for (JsonNode n : board(token, scope).get("entries")) {
            if (n.get("id").asText().equals(id)) {
                return n;
            }
        }
        return null;
    }

    private void addChild(String token, String schoolId) throws Exception {
        mvc.perform(post("/app/api/me/children").header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new NewChildRequest("Kuba", "fox", schoolId))))
                .andExpect(status().isCreated());
    }

    /** Hradec Králové schools from the fixtures; only this test puts children there. */
    private static final String HK_A = "102754713";
    private static final String HK_B = "181035901";

    @Test
    void schoolLeaderboardCountsOnlyActiveFamiliesAndChallengePoints() throws Exception {
        Challenge manual = challenge(ChallengeType.MANUAL, GoalKind.MANUAL, null, null, null, 30);

        String active = signIn(uniqueEmail());
        addChild(active, HK_A);
        completeManual(active, manual);  // the child (v1 fallback profile) completes: +30

        String inactive = signIn(uniqueEmail());  // child in the school, points but no activity → not counted
        addChild(inactive, HK_A);
        mvc.perform(post("/admin/api/family-app/families/" + familyId(inactive) + "/points")
                .header("Authorization", bearer(adminJwt())).contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileId\":\"" + firstProfileId(inactive) + "\",\"delta\":500,\"note\":\"bonus\"}"))
                .andExpect(status().isCreated());

        // One active family is below the privacy threshold (3): the school is hidden, the city still shows.
        JsonNode hidden = board(active, "school");
        assertThat(hidden.get("scope").asText()).isEqualTo("school");
        assertThat(hidden.get("title").asText()).isEqualTo("Hradec Králové");
        assertThat(boardEntry(active, "school", HK_A)).isNull();

        for (int i = 0; i < 2; i++) {
            String more = signIn(uniqueEmail());
            addChild(more, HK_A);
            completeManual(more, manual);
        }
        // A family at another school of the city, no activity yet: sees the board, isn't counted.
        String lazy = signIn(uniqueEmail());
        addChild(lazy, HK_B);
        JsonNode mine = boardEntry(active, "school", HK_A);
        assertThat(mine).isNotNull();
        assertThat(mine.get("score").asLong()).isEqualTo(30);
        assertThat(mine.get("activeFamilies").asInt()).isEqualTo(3);  // the inactive family isn't counted
        assertThat(mine.get("rank").asInt()).isEqualTo(1);
        assertThat(mine.get("isMine").asBoolean()).isTrue();
        assertThat(mine.get("subtitle").asText()).isEqualTo("Sokolská 581");
        assertThat(mine.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "rank", "id", "name", "subtitle", "score", "activeFamilies", "isMine");
        assertThat(boardEntry(lazy, "school", HK_A).get("isMine").asBoolean()).isFalse();
        assertThat(boardEntry(active, "school", HK_B)).isNull(); // one family, below the threshold

        // No school → no city.
        String noSchool = signIn(uniqueEmail());
        JsonNode none = board(noSchool, "school");
        assertThat(none.get("title").isNull()).isTrue();
        assertThat(none.get("entries").size()).isZero();

        mvc.perform(get("/app/api/leaderboard").param("scope", "class").header("Authorization", bearer(active)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/app/api/leaderboard").param("scope", "kindergarten").header("Authorization", bearer(active)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void archivingARunningChallengeFailsUnfinishedProgress() throws Exception {
        Challenge c = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 30);
        String unfinished = signInAdult(uniqueEmail());
        upload(unfinished, List.of(day(today, 2_000, 0)));
        String done = signInAdult(uniqueEmail());
        upload(done, List.of(day(today, 12_000, 0)));

        mvc.perform(post("/admin/api/family-app/challenges/" + c.getId() + "/archive")
                .header("Authorization", bearer(adminJwt()))).andExpect(status().isOk());

        assertThat(progress.findByChallengeIdAndProfileId(c.getId(), firstProfileId(unfinished)).orElseThrow().getStatus())
                .isEqualTo(ProgressStatus.FAILED);
        assertThat(progress.findByChallengeIdAndProfileId(c.getId(), firstProfileId(done)).orElseThrow().getStatus())
                .isEqualTo(ProgressStatus.COMPLETED);
        AuditLog entry = auditLog.findAll().stream().filter(a -> c.getId().equals(a.getEntityId()))
                .max(Comparator.comparing(AuditLog::getCreatedAt)).orElseThrow();
        assertThat(entry.getAction()).isEqualTo("familyapp.challenge.archive");
        assertThat(entry.getMeta()).contains("\"failedProgress\":1");
    }

    @Test
    void statsReflectActivityCompletionsAndRedemptions() throws Exception {
        String jwt = bearer(adminJwt());
        JsonNode before = read(mvc.perform(get("/admin/api/family-app/stats").header("Authorization", jwt))
                .andExpect(status().isOk()));

        challenge(ChallengeType.STEPS, GoalKind.TOTAL, 1_000, null, null, 30);
        String token = signInAdult(uniqueEmail());
        upload(token, List.of(day(today, 2_000, 0)));
        Reward r = new Reward();
        r.setType(RewardType.PHYSICAL);
        r.setTitle("Ponožky");
        r.setPricePoints(10);
        r.setStatus(RewardStatus.PUBLISHED);
        r = rewards.save(r);
        mvc.perform(post("/app/api/rewards/" + r.getId() + "/redeem").header("Authorization", bearer(token)))
                .andExpect(status().isCreated());

        JsonNode after = read(mvc.perform(get("/admin/api/family-app/stats").header("Authorization", jwt)));
        for (var field : List.of("familiesTotal", "activeFamiliesWeek", "activeFamiliesMonth",
                "challengesCompletedWeek", "challengesCompletedMonth", "pendingPickups", "adultProfiles",
                "activeAdultProfilesWeek")) {
            assertThat(after.get(field).asLong() - before.get(field).asLong()).as(field).isEqualTo(1);
        }
        assertThat(after.get("pointsAwardedWeek").asLong() - before.get("pointsAwardedWeek").asLong()).isEqualTo(30);
        assertThat(after.get("pointsAwardedMonth").asLong() - before.get("pointsAwardedMonth").asLong()).isEqualTo(30);
        assertThat(after.at("/redemptionsMonth/pending_pickup").asLong()
                - before.at("/redemptionsMonth/pending_pickup").asLong()).isEqualTo(1);
        assertThat(after.get("redemptionsMonth").fieldNames()).toIterable().contains("handed_over", "code_issued", "expired");

        String trainer = bearer(jwtService.issue(new cz.hopik4kids.cms.usersrbac.security.AppUserPrincipal(trainerUser())));
        mvc.perform(get("/admin/api/family-app/stats").header("Authorization", trainer)).andExpect(status().isForbidden());
    }

    @Test
    void familySearchPagesAndAdminDetailHasNewFields() throws Exception {
        String tag = "Hledej" + UUID.randomUUID().toString().substring(0, 8);
        for (int i = 0; i < 3; i++) {
            signIn("rodic-" + tag.toLowerCase() + "-" + i + "@example.cz");
        }
        String jwt = bearer(adminJwt());
        mvc.perform(get("/admin/api/family-app/families").param("email", tag.toUpperCase()).param("pageSize", "2")
                        .header("Authorization", jwt))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(2));
        mvc.perform(get("/admin/api/family-app/families").param("email", tag).param("pageSize", "2").param("page", "2")
                        .header("Authorization", jwt))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1));
        // LIKE wildcards are literal.
        mvc.perform(get("/admin/api/family-app/families").param("email", tag + "%").header("Authorization", jwt))
                .andExpect(jsonPath("$.total").value(0));

        Challenge c = challenge(ChallengeType.DISTANCE, GoalKind.DAILY, null, 2_000, 2, 30);
        String token = signInAdult(uniqueEmail());
        upload(token, List.of(day(today, 0, 2_500)));
        String familyId = familyId(token);
        mvc.perform(post("/admin/api/family-app/families/" + familyId + "/points").header("Authorization", jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileId\":\"" + firstProfileId(token) + "\",\"delta\":5,\"note\":\"bonus\"}"));

        mvc.perform(get("/admin/api/family-app/families/" + familyId).header("Authorization", jwt))
                .andExpect(jsonPath("$.progress[0].challengeId").value(c.getId()))
                .andExpect(jsonPath("$.progress[0].challengeTitle").value(c.getTitle()))
                .andExpect(jsonPath("$.progress[0].challengeType").value("distance"))
                .andExpect(jsonPath("$.progress[0].goalKind").value("daily"))
                .andExpect(jsonPath("$.progress[0].dailyTarget").value(2000))
                .andExpect(jsonPath("$.progress[0].requiredDays").value(2))
                .andExpect(jsonPath("$.progress[0].current").value(1))
                .andExpect(jsonPath("$.ledger[0].createdByName").value("Owner"));
    }

    private cz.hopik4kids.cms.usersrbac.domain.User trainerUser() {
        var u = new cz.hopik4kids.cms.usersrbac.domain.User();
        u.setName("Trenér");
        u.setEmail("trener-" + UUID.randomUUID() + "@hopik4kids.cz");
        u.setRole(cz.hopik4kids.cms.usersrbac.domain.Role.TRAINER);
        u.setStatus(cz.hopik4kids.cms.usersrbac.domain.UserStatus.ACTIVE);
        return users.save(u);
    }
}
