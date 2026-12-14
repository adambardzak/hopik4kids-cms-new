package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.core.domain.Location;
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

    private JsonNode boardEntry(String token, String scope, String id) throws Exception {
        JsonNode rows = read(mvc.perform(get("/app/api/leaderboard").param("scope", scope)
                .header("Authorization", bearer(token))).andExpect(status().isOk()));
        for (JsonNode n : rows) {
            if (n.get("id").asText().equals(id)) {
                return n;
            }
        }
        return null;
    }

    private void addChild(String token, Location kg, String classId) throws Exception {
        mvc.perform(post("/app/api/me/children").header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new NewChildRequest("Kuba", "fox", kg.getId(), classId))))
                .andExpect(status().isCreated());
    }

    @Test
    void leaderboardCountsOnlyActiveFamiliesAndChallengePoints() throws Exception {
        Location kg = kindergarten(true);
        var cls = kgClass(kg, "Berušky", true);
        challenge(ChallengeType.STEPS, GoalKind.TOTAL, 1_000, null, null, 30);

        String active = signIn(uniqueEmail());
        addChild(active, kg, cls.getId());
        upload(active, List.of(day(today, 2_000, 0))).andExpect(status().isNoContent());  // completes: +30

        String inactive = signIn(uniqueEmail());  // child in the class, points but no activity → not counted
        addChild(inactive, kg, cls.getId());
        mvc.perform(post("/admin/api/family-app/families/" + familyId(inactive) + "/points")
                .header("Authorization", bearer(adminJwt())).contentType(MediaType.APPLICATION_JSON)
                .content("{\"delta\":500,\"note\":\"bonus\"}")).andExpect(status().isCreated());

        // One active family is below the privacy threshold (3): the class and kindergarten are hidden.
        assertThat(boardEntry(active, "class", cls.getId())).isNull();
        assertThat(boardEntry(active, "kindergarten", kg.getId())).isNull();

        for (int i = 0; i < 2; i++) {
            String more = signIn(uniqueEmail());
            addChild(more, kg, cls.getId());
            upload(more, List.of(day(today, 2_000, 0))).andExpect(status().isNoContent());
        }
        JsonNode mine = boardEntry(active, "class", cls.getId());
        assertThat(mine).isNotNull();
        assertThat(mine.get("score").asLong()).isEqualTo(30);
        assertThat(mine.get("activeFamilies").asInt()).isEqualTo(3);  // the inactive family isn't counted
        assertThat(mine.get("kindergartenName").asText()).isEqualTo(kg.getName());
        assertThat(mine.get("scope").asText()).isEqualTo("class");
        assertThat(mine.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "rank", "scope", "id", "name", "kindergartenName", "score", "activeFamilies");

        JsonNode kgs = read(mvc.perform(get("/app/api/leaderboard").param("scope", "kindergarten")
                .header("Authorization", bearer(active))));
        assertThat(kgs.findValuesAsText("id")).contains(kg.getId());
        mvc.perform(get("/app/api/leaderboard").param("scope", "family").header("Authorization", bearer(active)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void archivingARunningChallengeFailsUnfinishedProgress() throws Exception {
        Challenge c = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 30);
        String unfinished = signIn(uniqueEmail());
        upload(unfinished, List.of(day(today, 2_000, 0)));
        String done = signIn(uniqueEmail());
        upload(done, List.of(day(today, 12_000, 0)));

        mvc.perform(post("/admin/api/family-app/challenges/" + c.getId() + "/archive")
                .header("Authorization", bearer(adminJwt()))).andExpect(status().isOk());

        assertThat(progress.findByChallengeIdAndFamilyId(c.getId(), familyId(unfinished)).orElseThrow().getStatus())
                .isEqualTo(ProgressStatus.FAILED);
        assertThat(progress.findByChallengeIdAndFamilyId(c.getId(), familyId(done)).orElseThrow().getStatus())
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
        String token = signIn(uniqueEmail());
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
                "challengesCompletedWeek", "challengesCompletedMonth", "pendingPickups")) {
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
        String token = signIn(uniqueEmail());
        upload(token, List.of(day(today, 0, 2_500)));
        String familyId = familyId(token);
        mvc.perform(post("/admin/api/family-app/families/" + familyId + "/points").header("Authorization", jwt)
                .contentType(MediaType.APPLICATION_JSON).content("{\"delta\":5,\"note\":\"bonus\"}"));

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
