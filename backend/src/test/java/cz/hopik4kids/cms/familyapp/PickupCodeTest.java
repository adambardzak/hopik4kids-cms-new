package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.domain.Reward;
import cz.hopik4kids.cms.familyapp.domain.RewardStatus;
import cz.hopik4kids.cms.familyapp.domain.RewardType;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import cz.hopik4kids.cms.familyapp.service.PickupCodeBackfill;
import cz.hopik4kids.cms.familyapp.service.PickupCodes;
import cz.hopik4kids.cms.familyapp.service.RewardService;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.usersrbac.domain.AuditLog;
import cz.hopik4kids.cms.usersrbac.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Short pickup code: format, scan by code, rate limit, audit, SQL kindergarten filter with paging. */
class PickupCodeTest extends FamilyAppTestBase {

    private static final String CODE_PATTERN = "^[A-HJKMNP-Z2-9]{4}-[A-HJKMNP-Z2-9]{4}$";

    @Autowired RewardRepository rewards;
    @Autowired RedemptionRepository redemptions;
    @Autowired PointsLedgerRepository ledger;
    @Autowired AuditLogRepository auditLog;
    @Autowired PickupCodeBackfill backfill;
    @Autowired JdbcTemplate jdbc;

    private Reward physical() {
        Reward r = new Reward();
        r.setType(RewardType.PHYSICAL);
        r.setTitle("Ponožky " + UUID.randomUUID().toString().substring(0, 6));
        r.setPricePoints(10);
        r.setStatus(RewardStatus.PUBLISHED);
        return rewards.save(r);
    }

    /** Family with points and a child in the class; returns [token, redemption JSON]. */
    private Object[] familyWithPickup(Location kg, String classId, Reward r) throws Exception {
        String token = signIn(uniqueEmail());
        String familyId = read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))).at("/family/id").asText();
        PointsLedgerEntry e = new PointsLedgerEntry();
        e.setFamilyId(familyId);
        e.setDelta(100);
        e.setReason(PointsReason.ADMIN_ADJUSTMENT);
        ledger.save(e);
        mvc.perform(post("/app/api/me/children").header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new NewChildRequest("Ema", "owl", kg.getId(), classId))));
        JsonNode red = read(mvc.perform(post("/app/api/rewards/" + r.getId() + "/redeem")
                .header("Authorization", bearer(token))).andExpect(status().isCreated()));
        return new Object[]{token, red};
    }

    private ResultActions scan(Map<String, String> body) throws Exception {
        return mvc.perform(post("/admin/api/family-app/pickups/scan").header("Authorization", bearer(adminJwt()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    @Test
    void physicalRedemptionGetsAShortCodeThatScans() throws Exception {
        Location kg = kindergarten(true);
        var cls = kgClass(kg, "Berušky", true);
        Object[] f = familyWithPickup(kg, cls.getId(), physical());
        String token = (String) f[0];
        JsonNode red = (JsonNode) f[1];
        String code = red.get("pickupCode").asText();
        assertThat(code).matches(CODE_PATTERN);

        // At rest: encrypted + hash, never plain.
        Map<String, Object> row = jdbc.queryForMap("select pickup_code, pickup_code_hash from redemption where id = ?",
                red.get("id").asText());
        assertThat((String) row.get("pickup_code")).doesNotContain(code.replace("-", ""));
        assertThat(row.get("pickup_code_hash")).isEqualTo(PickupCodes.hash(code.replace("-", "")));

        mvc.perform(get("/app/api/redemptions").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$[0].pickupCode").value(code));

        // Case-insensitive, dashes and spaces ignored.
        String typed = " " + code.toLowerCase().replace("-", " ").substring(0, 6) + "-" + code.toLowerCase().substring(6);
        scan(Map.of("code", typed)).andExpect(status().isOk())
                .andExpect(jsonPath("$.redemptionId").value(red.get("id").asText()))
                .andExpect(jsonPath("$.children[0].nickname").value("Ema"))
                .andExpect(jsonPath("$.children[0].kindergartenId").value(kg.getId()))
                .andExpect(jsonPath("$.children[0].classId").value(cls.getId()));
        // The QR token still works.
        scan(Map.of("token", red.get("pickupToken").asText())).andExpect(status().isOk());

        // After handover the code no longer resolves and the app stops showing it.
        mvc.perform(post("/admin/api/family-app/redemptions/" + red.get("id").asText() + "/hand-over")
                .header("Authorization", bearer(adminJwt()))).andExpect(status().isOk());
        scan(Map.of("code", code)).andExpect(status().isNotFound());
        mvc.perform(get("/app/api/redemptions").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$[0].pickupCode").isEmpty());
    }

    @Test
    void failedCodeLookupsAreAuditedAndScansAreRateLimited() throws Exception {
        long before = auditLog.findAll().stream().filter(a -> a.getAction().equals("familyapp.pickup.code_not_found")).count();
        scan(Map.of("code", "AAAA-AAAA")).andExpect(status().isNotFound());
        scan(Map.of("code", "nonsense")).andExpect(status().isNotFound());
        long after = auditLog.findAll().stream().map(AuditLog::getAction)
                .filter("familyapp.pickup.code_not_found"::equals).count();
        assertThat(after - before).isEqualTo(2);
        scan(Map.of()).andExpect(status().isBadRequest());

        int last = 0;
        for (int i = 0; i < 30; i++) {
            last = scan(Map.of("code", "BBBB-BBBB")).andReturn().getResponse().getStatus();
        }
        assertThat(last).isEqualTo(429);
    }

    @Test
    void kindergartenFilterRunsInSqlWithPaging() throws Exception {
        Location kg = kindergarten(true);
        var cls = kgClass(kg, "Žabičky", true);
        Reward r = physical();
        for (int i = 0; i < 3; i++) {
            familyWithPickup(kg, cls.getId(), r);
        }
        familyWithPickup(kindergarten(true), null, r); // other kindergarten, no child → not listed
        mvc.perform(get("/admin/api/family-app/redemptions").param("kindergartenId", kg.getId()).param("pageSize", "2")
                        .header("Authorization", bearer(adminJwt())))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.pageSize").value(2))
                .andExpect(jsonPath("$.items[0].children[0].kindergartenId").value(kg.getId()));
        mvc.perform(get("/admin/api/family-app/redemptions").param("kindergartenId", kg.getId()).param("page", "2")
                        .param("pageSize", "2").header("Authorization", bearer(adminJwt())))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.page").value(2));
    }

    @Test
    void codeGenerationRetriesOnCollisionAndBackfillsOldPickups() {
        RedemptionRepository repo = mock(RedemptionRepository.class);
        when(repo.existsByPickupCodeHashAndStatus(anyString(), eq(RedemptionStatus.PENDING_PICKUP)))
                .thenReturn(true, true, false);
        Redemption red = new Redemption();
        RewardService.assignPickupCode(red, repo);
        verify(repo, times(3)).existsByPickupCodeHashAndStatus(anyString(), eq(RedemptionStatus.PENDING_PICKUP));
        assertThat(PickupCodes.display(red.getPickupCode())).matches(CODE_PATTERN);
        assertThat(PickupCodes.normalize("ab-cd 234")).isNull();     // 7 characters
        assertThat(PickupCodes.normalize("ab-cd 2345")).isEqualTo("ABCD2345");
        assertThat(PickupCodes.normalize("abcd-0123")).isNull();     // 0 and 1 are not in the alphabet
        assertThat(PickupCodes.normalize(" abcd-efgh ")).isEqualTo("ABCDEFGH");

        // A pending pickup from before V36 gets a code on startup.
        Reward r = physical();
        Redemption old = new Redemption();
        old.setRewardId(r.getId());
        old.setStatus(RedemptionStatus.PENDING_PICKUP);
        old.setPointsSpent(10);
        old.setPickupDeadline(Instant.now().plus(Duration.ofDays(5)));
        old = redemptions.save(old);
        backfill.backfill();
        assertThat(redemptions.findById(old.getId()).orElseThrow().getPickupCodeHash()).isNotNull();
    }
}
