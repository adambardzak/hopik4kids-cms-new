package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.core.domain.Media;
import cz.hopik4kids.cms.core.repository.MediaRepository;
import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.domain.Reward;
import cz.hopik4kids.cms.familyapp.domain.RewardStatus;
import cz.hopik4kids.cms.familyapp.domain.RewardType;
import cz.hopik4kids.cms.familyapp.domain.Sponsor;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import cz.hopik4kids.cms.familyapp.repository.SponsorRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.security.FamilySessionService;
import cz.hopik4kids.cms.familyapp.service.PickupExpiryJob;
import cz.hopik4kids.cms.familyapp.service.RewardService;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.kernel.crypto.TokenGenerator;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.usersrbac.domain.Role;
import cz.hopik4kids.cms.usersrbac.domain.User;
import cz.hopik4kids.cms.usersrbac.domain.UserStatus;
import cz.hopik4kids.cms.usersrbac.repository.AuditLogRepository;
import cz.hopik4kids.cms.usersrbac.security.AppUserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Rewards, redeeming (§4.4), handover, expiry (§4.5), code import and family deletion. */
class RewardTest extends FamilyAppTestBase {

    @Autowired RewardRepository rewards;
    @Autowired RedemptionRepository redemptions;
    @Autowired PointsLedgerRepository ledger;
    @Autowired SponsorRepository sponsors;
    @Autowired MediaRepository media;
    @Autowired RewardService rewardService;
    @Autowired FamilySessionService sessions;
    @Autowired PickupExpiryJob expiryJob;
    @Autowired AuditLogRepository auditLog;
    @Autowired JdbcTemplate jdbc;

    // --- helpers ----------------------------------------------------------------------

    private Reward reward(RewardType type, int price, Integer stock) {
        Reward r = new Reward();
        r.setType(type);
        r.setTitle("Odměna " + UUID.randomUUID().toString().substring(0, 6));
        r.setPricePoints(price);
        r.setStockLeft(stock);
        r.setStatus(RewardStatus.PUBLISHED);
        return rewards.save(r);
    }

    private String familyId(String token) throws Exception {
        return read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))).at("/family/id").asText();
    }

    private void grant(String familyId, int points) {
        PointsLedgerEntry e = new PointsLedgerEntry();
        e.setFamilyId(familyId);
        e.setDelta(points);
        e.setReason(PointsReason.ADMIN_ADJUSTMENT);
        e.setNote("test");
        ledger.save(e);
    }

    /** Signed-in family with points. */
    private String family(int points) throws Exception {
        String token = signIn(uniqueEmail());
        grant(familyId(token), points);
        return token;
    }

    private ResultActions redeem(String token, String rewardId) throws Exception {
        return mvc.perform(post("/app/api/rewards/" + rewardId + "/redeem").header("Authorization", bearer(token)));
    }

    private long balance(String token) throws Exception {
        return read(mvc.perform(get("/app/api/points").header("Authorization", bearer(token)))).get("balance").asLong();
    }

    private void importCodes(String rewardId, List<String> codes) throws Exception {
        mvc.perform(post("/admin/api/family-app/rewards/" + rewardId + "/codes").header("Authorization", bearer(adminJwt()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(codes))).andExpect(status().isOk());
    }

    private String trainerJwt() {
        User u = new User();
        u.setName("Trenér Test");
        u.setEmail("trener-" + UUID.randomUUID() + "@hopik4kids.cz");
        u.setRole(Role.TRAINER);
        u.setStatus(UserStatus.ACTIVE);
        u = users.save(u);
        return jwtService.issue(new AppUserPrincipal(u));
    }

    // --- catalogue --------------------------------------------------------------------

    @Test
    void listShowsAvailableRewardsIncludingSoldOut() throws Exception {
        String token = family(0);
        Media logo = new Media();
        logo.setUrl("http://localhost:8080/media/logo.png");
        logo = media.save(logo);
        Sponsor sp = new Sponsor();
        sp.setName("Sportovní obchod");
        sp.setLogoMediaId(logo.getId());
        sp = sponsors.save(sp);

        Reward soldOut = reward(RewardType.PHYSICAL, 10, 0);
        soldOut.setSponsorId(sp.getId());
        rewards.save(soldOut);
        Reward expired = reward(RewardType.PHYSICAL, 10, 5);
        expired.setAvailableUntil(Instant.now().minusSeconds(60));
        rewards.save(expired);
        Reward draft = reward(RewardType.PHYSICAL, 10, 5);
        draft.setStatus(RewardStatus.DRAFT);
        rewards.save(draft);

        JsonNode list = read(mvc.perform(get("/app/api/rewards").header("Authorization", bearer(token))));
        assertThat(list.findValuesAsText("id")).contains(soldOut.getId()).doesNotContain(expired.getId(), draft.getId());
        mvc.perform(get("/app/api/rewards/" + soldOut.getId()).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.stockLeft").value(0))
                .andExpect(jsonPath("$.type").value("physical"))
                .andExpect(jsonPath("$.imageUrl").isEmpty())
                .andExpect(jsonPath("$.sponsorId").value(sp.getId()));
        mvc.perform(get("/app/api/rewards/" + draft.getId()).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/app/api/sponsors/" + sp.getId()).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.name").value("Sportovní obchod"))
                .andExpect(jsonPath("$.logoUrl").value("http://localhost:8080/media/logo.png"))
                .andExpect(jsonPath("$.websiteUrl").isEmpty());

        mvc.perform(delete("/admin/api/family-app/sponsors/" + sp.getId()).header("Authorization", bearer(adminJwt())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SPONSOR_IN_USE"));
    }

    // --- redeem -----------------------------------------------------------------------

    @Test
    void redeemPhysicalReward() throws Exception {
        String token = family(100);
        Reward r = reward(RewardType.PHYSICAL, 60, 2);

        JsonNode red = read(redeem(token, r.getId()).andExpect(status().isCreated()));
        assertThat(red.get("status").asText()).isEqualTo("pending_pickup");
        assertThat(red.get("pointsSpent").asInt()).isEqualTo(60);
        assertThat(red.get("code").isNull()).isTrue();
        String pickupToken = red.get("pickupToken").asText();
        assertThat(pickupToken).matches("[A-Za-z0-9_-]{43}"); // 256 bits, URL-safe
        assertThat(Instant.parse(red.get("pickupDeadline").asText()))
                .isBetween(Instant.now().plus(Duration.ofDays(13)), Instant.now().plus(Duration.ofDays(15)));

        assertThat(balance(token)).isEqualTo(40);
        assertThat(rewards.findById(r.getId()).orElseThrow().getStockLeft()).isEqualTo(1);
        PointsLedgerEntry e = ledger.findByFamilyIdOrderByCreatedAtDesc(familyId(token)).get(0);
        assertThat(e.getReason()).isEqualTo(PointsReason.REDEMPTION);
        assertThat(e.getDelta()).isEqualTo(-60);
        assertThat(e.getRedemptionId()).isEqualTo(red.get("id").asText());

        // Token at rest: encrypted (recoverable for the app) + SHA-256 for scanning; never in plain text.
        Map<String, Object> row = jdbc.queryForMap("select pickup_token, pickup_token_hash from redemption where id = ?",
                red.get("id").asText());
        assertThat((String) row.get("pickup_token")).isNotEqualTo(pickupToken).doesNotContain(pickupToken);
        assertThat(row.get("pickup_token_hash")).isEqualTo(TokenGenerator.hash(pickupToken));

        mvc.perform(get("/app/api/redemptions").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$[0].id").value(red.get("id").asText()))
                .andExpect(jsonPath("$[0].pickupToken").value(pickupToken))
                .andExpect(jsonPath("$[0].familyId").value(familyId(token)));
    }

    @Test
    void redeemCodeReward() throws Exception {
        String token = family(100);
        Reward r = reward(RewardType.CODE, 30, null);
        importCodes(r.getId(), List.of("SLEVA-A", "SLEVA-B"));
        mvc.perform(get("/app/api/rewards/" + r.getId()).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.stockLeft").value(2));

        redeem(token, r.getId()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("code_issued"))
                .andExpect(jsonPath("$.code").value("SLEVA-A"))
                .andExpect(jsonPath("$.pickupToken").isEmpty())
                .andExpect(jsonPath("$.pickupDeadline").isEmpty());
        redeem(token, r.getId()).andExpect(jsonPath("$.code").value("SLEVA-B"));
        mvc.perform(get("/app/api/rewards/" + r.getId()).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.stockLeft").value(0));
        assertThat(balance(token)).isEqualTo(40);
    }

    @Test
    void refusalsChangeNothing() throws Exception {
        String token = family(50);
        String familyId = familyId(token);
        Reward expensive = reward(RewardType.PHYSICAL, 80, 3);
        Reward soldOut = reward(RewardType.PHYSICAL, 10, 0);
        Reward noCodes = reward(RewardType.CODE, 10, 5);
        Reward archived = reward(RewardType.PHYSICAL, 10, 3);
        archived.setStatus(RewardStatus.ARCHIVED);
        rewards.save(archived);

        redeem(token, expensive.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INSUFFICIENT_POINTS"));
        redeem(token, soldOut.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OUT_OF_STOCK"));
        redeem(token, noCodes.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("NO_CODES_LEFT"));
        redeem(token, archived.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REWARD_UNAVAILABLE"));

        assertThat(balance(token)).isEqualTo(50);
        assertThat(ledger.findByFamilyIdOrderByCreatedAtDesc(familyId)).hasSize(1);
        assertThat(redemptions.findByFamilyIdOrderByCreatedAtDesc(familyId)).isEmpty();
        assertThat(rewards.findById(expensive.getId()).orElseThrow().getStockLeft()).isEqualTo(3);
        assertThat(rewards.findById(noCodes.getId()).orElseThrow().getStockLeft()).isEqualTo(5);
    }

    @Test
    void concurrentRedeemsOfTheLastItem() throws Exception {
        Reward last = reward(RewardType.PHYSICAL, 10, 1);
        Reward lastCode = reward(RewardType.CODE, 10, null);
        importCodes(lastCode.getId(), List.of("POSLEDNI"));
        List<FamilyPrincipal> fams = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            fams.add(sessions.authenticate(family(100)).orElseThrow());
        }

        for (Reward r : List.of(last, lastCode)) {
            ExecutorService pool = Executors.newFixedThreadPool(fams.size());
            CountDownLatch start = new CountDownLatch(1);
            List<Object> results = Collections.synchronizedList(new ArrayList<>());
            List<Future<?>> futures = new ArrayList<>();
            for (FamilyPrincipal p : fams) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        results.add(rewardService.redeem(p, r.getId()));
                    } catch (ApiException e) {
                        results.add(e.getCode());
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> f : futures) {
                f.get(30, TimeUnit.SECONDS);
            }
            pool.shutdown();

            assertThat(results).hasSize(5);
            assertThat(results.stream().filter(x -> !(x instanceof String))).hasSize(1);
            assertThat(results.stream().filter(x -> x instanceof String))
                    .allMatch(c -> c.equals("OUT_OF_STOCK") || c.equals("NO_CODES_LEFT"));
            assertThat(redemptions.countByRewardId(r.getId())).isEqualTo(1);
        }
        assertThat(rewards.findById(last.getId()).orElseThrow().getStockLeft()).isZero();
    }

    // --- handover ---------------------------------------------------------------------

    @Test
    void adminHandsOverRewardsAndTrainersCannot() throws Exception {
        String email = uniqueEmail();
        String token = signIn(email);
        grant(familyId(token), 100);
        Location kg = kindergarten(true);
        var cls = kgClass(kg, "Berušky", true);
        mvc.perform(post("/app/api/me/children").header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new NewChildRequest("Kuba", "fox", kg.getId(), cls.getId()))));
        Reward r = reward(RewardType.PHYSICAL, 50, 5);
        JsonNode red = read(redeem(token, r.getId()));
        String redemptionId = red.get("id").asText();
        String trainer = bearer(trainerJwt());
        String admin = bearer(adminJwt());
        String scanBody = json.writeValueAsString(Map.of("token", red.get("pickupToken").asText()));

        // Reward pickup is for the office (owner/admin) only; trainers have no access to it.
        mvc.perform(post("/admin/api/family-app/pickups/scan").header("Authorization", trainer)
                .contentType(MediaType.APPLICATION_JSON).content(scanBody)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/api/family-app/redemptions").param("kindergartenId", kg.getId())
                .header("Authorization", trainer)).andExpect(status().isForbidden());
        mvc.perform(post("/admin/api/family-app/redemptions/" + redemptionId + "/hand-over").header("Authorization", trainer))
                .andExpect(status().isForbidden());

        mvc.perform(post("/admin/api/family-app/pickups/scan").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(scanBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.redemptionId").value(redemptionId))
                .andExpect(jsonPath("$.rewardTitle").value(r.getTitle()))
                .andExpect(jsonPath("$.status").value("pending_pickup"))
                .andExpect(jsonPath("$.children[0].nickname").value("Kuba"))
                .andExpect(jsonPath("$.children[0].className").value("Berušky"));

        mvc.perform(get("/admin/api/family-app/redemptions").param("kindergartenId", kg.getId())
                        .header("Authorization", admin))
                .andExpect(jsonPath("$.items[0].redemptionId").value(redemptionId))
                .andExpect(jsonPath("$.items[0].parentEmails[0]").value(email))
                .andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/admin/api/family-app/redemptions").param("kindergartenId", "jina-skolka")
                .header("Authorization", admin)).andExpect(jsonPath("$.total").value(0));
        // Trainers can't manage rewards.
        mvc.perform(get("/admin/api/family-app/rewards").header("Authorization", trainer)).andExpect(status().isForbidden());

        long auditBefore = auditLog.count();
        mvc.perform(post("/admin/api/family-app/redemptions/" + redemptionId + "/hand-over").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("handed_over"));
        mvc.perform(post("/admin/api/family-app/redemptions/" + redemptionId + "/hand-over").header("Authorization", admin))
                .andExpect(status().isConflict());
        assertThat(auditLog.count() - auditBefore).isEqualTo(1);

        Redemption stored = redemptions.findById(redemptionId).orElseThrow();
        assertThat(stored.getHandedOverBy()).isNotNull();
        assertThat(stored.getHandedOverAt()).isNotNull();
        mvc.perform(get("/app/api/redemptions").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$[0].status").value("handed_over"))
                .andExpect(jsonPath("$[0].pickupToken").isEmpty());

        mvc.perform(post("/admin/api/family-app/pickups/scan").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"neznamy\"}")).andExpect(status().isNotFound());
    }

    // --- expiry -----------------------------------------------------------------------

    @Test
    void expiredPickupIsRefundedOnce() throws Exception {
        String token = family(100);
        String familyId = familyId(token);
        Reward r = reward(RewardType.PHYSICAL, 70, 3);
        String id = read(redeem(token, r.getId())).get("id").asText();
        assertThat(balance(token)).isEqualTo(30);

        assertThat(expiryJob.expire(Instant.now())).isZero();
        Instant later = Instant.now().plus(Duration.ofDays(15));
        assertThat(expiryJob.expire(later)).isGreaterThanOrEqualTo(1);
        assertThat(expiryJob.expire(later)).isZero();

        assertThat(redemptions.findById(id).orElseThrow().getStatus()).isEqualTo(RedemptionStatus.EXPIRED);
        assertThat(balance(token)).isEqualTo(100);
        assertThat(rewards.findById(r.getId()).orElseThrow().getStockLeft()).isEqualTo(3);
        assertThat(ledger.findByFamilyIdOrderByCreatedAtDesc(familyId).stream()
                .filter(e -> e.getReason() == PointsReason.REDEMPTION_REFUND)).hasSize(1);
        mvc.perform(get("/app/api/points").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.totalEarned").value(100));
    }

    // --- admin codes ------------------------------------------------------------------

    @Test
    void csvImportDedupes() throws Exception {
        Reward r = reward(RewardType.CODE, 10, null);
        String csv = "﻿code\nA1\nA2\nA1\n\n\"A3\";A4\nbad code\n";
        mvc.perform(multipart("/admin/api/family-app/rewards/" + r.getId() + "/codes")
                        .file(new MockMultipartFile("file", "kody.csv", "text/csv", csv.getBytes()))
                        .header("Authorization", bearer(adminJwt())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imported").value(4))
                .andExpect(jsonPath("$.skipped").value(1))
                .andExpect(jsonPath("$.invalid").value(1))
                .andExpect(jsonPath("$.freeCodes").value(4));

        mvc.perform(post("/admin/api/family-app/rewards/" + r.getId() + "/codes").header("Authorization", bearer(adminJwt()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"codes\":[\"A1\",\"A5\",\"A5\"]}"))
                .andExpect(jsonPath("$.imported").value(1))
                .andExpect(jsonPath("$.skipped").value(2))
                .andExpect(jsonPath("$.freeCodes").value(5));

        mvc.perform(get("/admin/api/family-app/rewards/" + r.getId()).header("Authorization", bearer(adminJwt())))
                .andExpect(jsonPath("$.freeCodes").value(5))
                .andExpect(jsonPath("$.usedCodes").value(0));

        Reward physical = reward(RewardType.PHYSICAL, 10, 1);
        mvc.perform(post("/admin/api/family-app/rewards/" + physical.getId() + "/codes").header("Authorization", bearer(adminJwt()))
                .contentType(MediaType.APPLICATION_JSON).content("[\"X\"]")).andExpect(status().isConflict());
    }

    @Test
    void adminRewardCrud() throws Exception {
        String jwt = bearer(adminJwt());
        long auditBefore = auditLog.count();
        JsonNode created = read(mvc.perform(post("/admin/api/family-app/rewards").header("Authorization", jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"physical\",\"title\":\"Ponožky Hopík\",\"pricePoints\":200,\"stockLeft\":25,\"pickupDays\":7}"))
                .andExpect(status().isCreated()));
        String id = created.get("id").asText();
        assertThat(created.get("status").asText()).isEqualTo("draft");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/admin/api/family-app/rewards/" + id)
                        .header("Authorization", jwt).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"physical\",\"title\":\"Ponožky Hopík\",\"pricePoints\":200,\"stockLeft\":30,\"status\":\"published\"}"))
                .andExpect(jsonPath("$.status").value("published"))
                .andExpect(jsonPath("$.stockLeft").value(30));
        mvc.perform(post("/admin/api/family-app/rewards").header("Authorization", jwt).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"physical\",\"title\":\"X\",\"pricePoints\":0}")).andExpect(status().isBadRequest());

        String token = family(500);
        redeem(token, id).andExpect(status().isCreated());
        mvc.perform(delete("/admin/api/family-app/rewards/" + id).header("Authorization", jwt))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REWARD_IN_USE"));
        assertThat(auditLog.count() - auditBefore).isEqualTo(2);
    }

    // --- deletion ---------------------------------------------------------------------

    @Test
    void deletingTheAccountAnonymisesRedemptions() throws Exception {
        String token = family(100);
        Reward r = reward(RewardType.PHYSICAL, 40, 4);
        String id = read(redeem(token, r.getId())).get("id").asText();
        assertThat(rewards.findById(r.getId()).orElseThrow().getStockLeft()).isEqualTo(3);

        mvc.perform(delete("/app/api/me").header("Authorization", bearer(token))).andExpect(status().isNoContent());

        Redemption kept = redemptions.findById(id).orElseThrow();
        assertThat(kept.getFamilyId()).isNull();
        assertThat(kept.getPickupToken()).isNull();
        assertThat(kept.getPickupTokenHash()).isNull();
        assertThat(kept.getStatus()).isEqualTo(RedemptionStatus.EXPIRED);
        assertThat(kept.getPointsSpent()).isEqualTo(40);
        assertThat(rewards.findById(r.getId()).orElseThrow().getStockLeft()).isEqualTo(4);
        // The family is gone, so no refund is ever written for it.
        expiryJob.expire(Instant.now().plus(Duration.ofDays(30)));
        assertThat(ledger.findAll()).noneMatch(e -> id.equals(e.getRedemptionId()));
    }
}
