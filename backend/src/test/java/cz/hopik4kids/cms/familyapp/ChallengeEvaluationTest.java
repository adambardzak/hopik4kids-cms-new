package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.domain.ActivitySource;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeProgress;
import cz.hopik4kids.cms.familyapp.domain.ChallengeStatus;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import cz.hopik4kids.cms.familyapp.domain.ProgressStatus;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.security.FamilySessionService;
import cz.hopik4kids.cms.familyapp.service.ActivityService;
import cz.hopik4kids.cms.familyapp.service.ChallengeFailJob;
import cz.hopik4kids.cms.familyapp.web.dto.DailyActivityRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Server-side evaluation (docs/family-app.md §4.1–4.3), activity validation, nightly failing. Since v2 the phone's
 * daily totals count for the parent's adult profile, so every household here has one.
 */
class ChallengeEvaluationTest extends ChallengeTestSupport {

    @Autowired ChallengeProgressRepository progress;
    @Autowired PointsLedgerRepository ledger;
    @Autowired ActivityService activityService;
    @Autowired FamilySessionService sessions;
    @Autowired ChallengeFailJob failJob;

    private String profileId(String token) throws Exception {
        return firstProfileId(token);
    }

    private long payouts(String profileId) {
        return ledger.findByProfileIdOrderByCreatedAtDesc(profileId).stream()
                .filter(e -> e.getReason() == PointsReason.CHALLENGE_COMPLETED).count();
    }

    // --- app reads ----------------------------------------------------------------

    @Test
    void listShowsPublishedChallengesRunningToday() throws Exception {
        String token = signInAdult(uniqueEmail());
        Challenge running = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 50);
        Challenge future = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 50,
                today.plusDays(1), today.plusDays(7));
        Challenge draft = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 50);
        draft.setStatus(ChallengeStatus.DRAFT);
        challenges.save(draft);

        JsonNode list = read(mvc.perform(get("/app/api/challenges").header("Authorization", bearer(token)))
                .andExpect(status().isOk()));
        assertThat(list.findValuesAsText("id")).containsExactly(running.getId());
        JsonNode c = list.get(0);
        assertThat(c.get("type").asText()).isEqualTo("steps");
        assertThat(c.get("goal").toString()).isEqualTo("{\"kind\":\"total\",\"target\":10000}");
        assertThat(c.get("startsOn").asText()).isEqualTo(today.minusDays(3).toString());
        assertThat(c.get("sponsorId").isNull()).isTrue();

        mvc.perform(get("/app/api/challenges/" + draft.getId()).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/app/api/challenges/" + future.getId()).header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    @Test
    void progressBeforeAnyDataIsInProgressWithZero() throws Exception {
        String token = signInAdult(uniqueEmail());
        Challenge daily = challenge(ChallengeType.STEPS, GoalKind.DAILY, null, 5_000, 3, 50);
        mvc.perform(get("/app/api/challenges/" + daily.getId() + "/progress").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("in_progress"))
                .andExpect(jsonPath("$.current").value(0))
                .andExpect(jsonPath("$.target").value(3))
                .andExpect(jsonPath("$.completedDays").value(0))
                .andExpect(jsonPath("$.completedAt").isEmpty())
                .andExpect(jsonPath("$.profileId").value(profileId(token)));
    }

    // --- evaluation ---------------------------------------------------------------

    @Test
    void totalGoalCompletesAndPaysOnce() throws Exception {
        String token = signInAdult(uniqueEmail());
        String profileId = profileId(token);
        Challenge c = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 50);

        upload(token, List.of(day(today.minusDays(2), 6_000, 4_000))).andExpect(status().isNoContent());
        mvc.perform(get("/app/api/challenges/" + c.getId() + "/progress").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.status").value("in_progress"))
                .andExpect(jsonPath("$.current").value(6000))
                .andExpect(jsonPath("$.source").value("healthkit"))
                .andExpect(jsonPath("$.completedDays").isEmpty());

        upload(token, List.of(day(today.minusDays(1), 4_500.4, 3_000))).andExpect(status().isNoContent());
        mvc.perform(get("/app/api/challenges/" + c.getId() + "/progress").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.current").value(10500))
                .andExpect(jsonPath("$.completedAt").isString());

        // Re-uploads, even with more steps, don't pay again.
        upload(token, List.of(day(today.minusDays(1), 9_000, 3_000), day(today, 2_000, 1_000)))
                .andExpect(status().isNoContent());
        assertThat(payouts(profileId)).isEqualTo(1);

        mvc.perform(get("/app/api/points").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.balance").value(50))
                .andExpect(jsonPath("$.totalEarned").value(50))
                .andExpect(jsonPath("$.earnedToday").value(50))
                .andExpect(jsonPath("$.dailyCap").value(100));
        mvc.perform(get("/app/api/points/ledger").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$[0].reason").value("challenge_completed"))
                .andExpect(jsonPath("$[0].challengeId").value(c.getId()))
                .andExpect(jsonPath("$[0].delta").value(50))
                .andExpect(jsonPath("$[0].redemptionId").isEmpty());
    }

    @Test
    void dailyGoalCountsDaysOverTheDailyTarget() throws Exception {
        String token = signInAdult(uniqueEmail());
        Challenge c = challenge(ChallengeType.DISTANCE, GoalKind.DAILY, null, 2_000, 3, 40);

        upload(token, List.of(day(today.minusDays(3), 100, 2_500), day(today.minusDays(2), 100, 1_999),
                day(today.minusDays(1), 100, 2_000))).andExpect(status().isNoContent());
        mvc.perform(get("/app/api/challenges/" + c.getId() + "/progress").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.status").value("in_progress"))
                .andExpect(jsonPath("$.current").value(2))
                .andExpect(jsonPath("$.completedDays").value(2))
                .andExpect(jsonPath("$.target").value(3));

        upload(token, List.of(day(today, 100, 3_000))).andExpect(status().isNoContent());
        mvc.perform(get("/app/api/challenges/" + c.getId() + "/progress").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.completedDays").value(3));
    }

    @Test
    void dataOutsideTheWindowDoesNotCount() throws Exception {
        String token = signInAdult(uniqueEmail());
        Challenge c = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 50,
                today.minusDays(1), today);
        upload(token, List.of(day(today.minusDays(5), 50_000, 0))).andExpect(status().isNoContent());
        assertThat(progress.findByChallengeIdAndProfileId(c.getId(), profileId(token))).isEmpty();
    }

    @Test
    void uploadsAfterTheGracePeriodDoNotCount() throws Exception {
        String token = signInAdult(uniqueEmail());
        Challenge c = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 50,
                today.minusDays(10), today.minusDays(4));
        c.setSyncGraceUntil(Instant.now().minusSeconds(60));
        challenges.save(c);

        upload(token, List.of(day(today.minusDays(5), 20_000, 0))).andExpect(status().isNoContent());

        assertThat(progress.findByChallengeIdAndProfileId(c.getId(), profileId(token))).isEmpty();
        assertThat(payouts(profileId(token))).isZero();
        mvc.perform(get("/app/api/challenges/" + c.getId() + "/progress").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.status").value("failed"))
                .andExpect(jsonPath("$.current").value(0));
    }

    @Test
    void dailyCapLimitsChallengePointsPerPragueDay() throws Exception {
        String token = signInAdult(uniqueEmail());
        String profileId = profileId(token);
        Challenge a = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 1_000, null, null, 80);
        Challenge b = challenge(ChallengeType.DISTANCE, GoalKind.TOTAL, 1_000, null, null, 80);

        upload(token, List.of(day(today, 5_000, 5_000))).andExpect(status().isNoContent());

        var rows = ledger.findByProfileIdOrderByCreatedAtDesc(profileId);
        assertThat(rows).hasSize(2);
        assertThat(rows.stream().mapToInt(e -> e.getDelta()).sum()).isEqualTo(100);
        assertThat(rows).extracting(e -> e.getChallengeId()).containsExactlyInAnyOrder(a.getId(), b.getId());
        assertThat(rows).anyMatch(e -> e.getDelta() == 20 && e.getNote() != null);
        mvc.perform(get("/app/api/points").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.earnedToday").value(100))
                .andExpect(jsonPath("$.balance").value(100));

        // Cap reached: a third completion today is recorded with 0 points.
        Challenge c = challenge(ChallengeType.MANUAL, GoalKind.MANUAL, null, null, null, 30);
        mvc.perform(post("/app/api/challenges/" + c.getId() + "/complete").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        assertThat(ledger.findByProfileIdOrderByCreatedAtDesc(profileId).get(0).getDelta()).isZero();
    }

    @Test
    void concurrentUploadsPayOnlyOnce() throws Exception {
        String token = signInAdult(uniqueEmail());
        String profileId = profileId(token);
        Challenge c = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 50);
        FamilyPrincipal principal = sessions.authenticate(token).orElseThrow();
        List<DailyActivityRequest> days = List.of(new DailyActivityRequest(today.toString(), 12_000d, 8_000d, "healthkit"));

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        IntStream.range(0, threads).forEach(i -> futures.add(pool.submit(() -> {
            try {
                start.await();
                activityService.upload(principal, days);
            } catch (Throwable t) {
                errors.add(t);
            }
            return null;
        })));
        start.countDown();
        for (Future<?> f : futures) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(errors).isEmpty();
        assertThat(payouts(profileId)).isEqualTo(1);
        assertThat(progress.findByChallengeIdAndProfileId(c.getId(), profileId)).get()
                .extracting(ChallengeProgress::getStatus).isEqualTo(ProgressStatus.COMPLETED);
    }

    // --- manual -------------------------------------------------------------------

    @Test
    void manualChallengeCompletesOnceAndOnlyManually() throws Exception {
        String token = signInAdult(uniqueEmail());
        String profileId = profileId(token);
        Challenge manual = challenge(ChallengeType.MANUAL, GoalKind.MANUAL, null, null, null, 30);
        Challenge steps = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 50);

        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/app/api/challenges/" + manual.getId() + "/complete").header("Authorization", bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("completed"))
                    .andExpect(jsonPath("$.source").value("manual"))
                    .andExpect(jsonPath("$.current").value(1))
                    .andExpect(jsonPath("$.target").value(1));
        }
        assertThat(payouts(profileId)).isEqualTo(1);

        mvc.perform(post("/app/api/challenges/" + steps.getId() + "/complete").header("Authorization", bearer(token)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("NOT_MANUAL"));

        Challenge ended = challenge(ChallengeType.MANUAL, GoalKind.MANUAL, null, null, null, 30,
                today.minusDays(10), today.minusDays(5));
        mvc.perform(post("/app/api/challenges/" + ended.getId() + "/complete").header("Authorization", bearer(token)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CHALLENGE_CLOSED"));
    }

    // --- nightly ------------------------------------------------------------------

    @Test
    void nightlyJobFailsUnfinishedProgressAfterGrace() throws Exception {
        String token = signInAdult(uniqueEmail());
        String profileId = profileId(token);
        Challenge c = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 50,
                today.minusDays(5), today);
        Challenge done = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 1_000, null, null, 10,
                today.minusDays(5), today);
        upload(token, List.of(day(today.minusDays(1), 2_000, 0))).andExpect(status().isNoContent());

        Instant afterGrace = today.plusDays(2).atTime(LocalTime.NOON).atZone(java.time.ZoneId.of("Europe/Prague")).toInstant();
        assertThat(failJob.failExpired(Instant.now())).isZero();
        assertThat(failJob.failExpired(afterGrace)).isGreaterThanOrEqualTo(1);
        assertThat(failJob.failExpired(afterGrace)).isZero(); // idempotent

        assertThat(progress.findByChallengeIdAndProfileId(c.getId(), profileId).orElseThrow().getStatus())
                .isEqualTo(ProgressStatus.FAILED);
        assertThat(progress.findByChallengeIdAndProfileId(done.getId(), profileId).orElseThrow().getStatus())
                .isEqualTo(ProgressStatus.COMPLETED);
    }

    // --- validation -----------------------------------------------------------------

    @Test
    void activityValidation() throws Exception {
        String token = signInAdult(uniqueEmail());
        List<Map<String, Object>> tooMany = IntStream.range(0, 32)
                .mapToObj(i -> day(today.minusDays(i), 1, 1)).toList();
        upload(token, tooMany).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("TOO_MANY_DAYS"));
        upload(token, List.of(day(today.plusDays(1), 1, 1))).andExpect(jsonPath("$.error.code").value("FUTURE_DATE"));
        upload(token, List.of(day(today.minusDays(40), 1, 1))).andExpect(jsonPath("$.error.code").value("DATE_TOO_OLD"));
        upload(token, List.of(day(today, 100_001, 1))).andExpect(jsonPath("$.error.code").value("INVALID_STEPS"));
        upload(token, List.of(day(today, 1, 100_001))).andExpect(jsonPath("$.error.code").value("INVALID_DISTANCEMETERS"));
        upload(token, List.of(day(today, -1, 1))).andExpect(status().isBadRequest());
        upload(token, List.of(day(today, 1, 1), day(today, 2, 2))).andExpect(jsonPath("$.error.code").value("DUPLICATE_DATE"));
        upload(token, List.of(Map.of("date", "2026-13-01", "steps", 1, "distanceMeters", 1, "source", "healthkit")))
                .andExpect(jsonPath("$.error.code").value("INVALID_DATE"));
        upload(token, List.of(Map.of("date", today.toString(), "steps", 1, "distanceMeters", 1, "source", "manual")))
                .andExpect(jsonPath("$.error.code").value("INVALID_SOURCE"));
        upload(token, List.of()).andExpect(status().isNoContent());
        upload(token, List.of(Map.of("date", today.toString(), "steps", 100_000, "distanceMeters", 99_999.6,
                "source", "health_connect"))).andExpect(status().isNoContent());
    }
}
