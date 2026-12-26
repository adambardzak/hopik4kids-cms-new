package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.WorkoutType;
import cz.hopik4kids.cms.familyapp.repository.ContentReportRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutPhotoRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutReactionRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import cz.hopik4kids.cms.familyapp.service.FamilyTime;
import cz.hopik4kids.cms.familyapp.workouts.Polyline;
import cz.hopik4kids.cms.familyapp.workouts.Polyline.Point;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Workouts (docs/app-v2.md §3, §4): import dedup and limits, recording with participants, XP caps and levels,
 * challenges from workouts, visibility, route privacy, reactions, photos, reports, deletion.
 */
class WorkoutTest extends ChallengeTestSupport {

    @Autowired WorkoutRepository workouts;
    @Autowired WorkoutPhotoRepository photos;
    @Autowired WorkoutReactionRepository reactions;
    @Autowired ContentReportRepository reports;
    @Value("${app.family.photo-dir}") String photoDir;

    /** A household: token, its adult profile and (optionally) a child profile. */
    private record Household(String token, String adult, String child, String familyId) {
    }

    private Household household(boolean withChild) throws Exception {
        String token = signIn(uniqueEmail());
        String adult = createProfile(token, "adult", "Táta", "bear", null);
        String child = withChild ? createProfile(token, "kindergarten", "Kuba", "fox", MS_37) : null;
        String familyId = read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))).at("/family/id").asText();
        return new Household(token, adult, child, familyId);
    }

    /** Yesterday at the given Prague hour (never in the future, always inside the test challenges). */
    private Instant at(int hour) {
        return today.minusDays(1).atTime(LocalTime.of(hour, 0)).atZone(FamilyTime.ZONE).toInstant();
    }

    private static Map<String, Object> item(String externalId, String type, Instant start, int minutes, Integer meters,
                                            String route) {
        Map<String, Object> m = new HashMap<>();
        m.put("externalId", externalId);
        m.put("type", type);
        m.put("startedAt", start.toString());
        m.put("endedAt", start.plusSeconds(minutes * 60L).toString());
        m.put("durationSec", minutes * 60);
        m.put("distanceM", meters);
        m.put("route", route);
        m.put("avgHeartRate", 142.6);
        return m;
    }

    private ResultActions importItems(String token, String profileId, List<Map<String, Object>> items) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("profileId", profileId);
        body.put("items", items);
        return mvc.perform(post("/app/api/workouts/import").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions record(String token, List<String> participants, String type, Instant start, int minutes,
                                 Integer meters, String route) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("participantIds", participants);
        body.put("type", type);
        body.put("startedAt", start.toString());
        body.put("endedAt", start.plusSeconds(minutes * 60L).toString());
        body.put("durationSec", minutes * 60);
        body.put("movingSec", minutes * 60 - 30);
        body.put("distanceM", meters);
        body.put("route", route);
        body.put("title", "Ranní běh");
        return mvc.perform(post("/app/api/workouts").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private String recordId(String token, List<String> participants, int minutes, String route) throws Exception {
        return read(record(token, participants, "run", at(7), minutes, 3_000, route).andExpect(status().isCreated()))
                .get("id").asText();
    }

    private ResultActions getWorkout(String token, String id) throws Exception {
        return mvc.perform(get("/app/api/workouts/" + id).header("Authorization", bearer(token)));
    }

    private JsonNode profile(String token, String profileId) throws Exception {
        for (JsonNode p : read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))).get("profiles")) {
            if (p.get("id").asText().equals(profileId)) {
                return p;
            }
        }
        throw new AssertionError("No profile " + profileId);
    }

    /** A straight line north from Plzeň, one point every ~55 m. */
    private static String line(double meters) {
        List<Point> pts = new ArrayList<>();
        double step = 0.0005;
        int n = (int) Math.ceil(meters / 55.6);
        for (int i = 0; i <= n; i++) {
            pts.add(new Point(49.74 + i * step, 13.37));
        }
        return Polyline.encode(pts);
    }

    /** Puts the given profiles (of different households) into one crew. */
    private void crew(String ownerToken, String ownerProfile, String... others) throws Exception {
        String name = cz.hopik4kids.cms.familyapp.service.CrewNames.ALL.get((int) (Math.random() * 30));
        JsonNode crew = read(mvc.perform(post("/app/api/crews").header("Authorization", bearer(ownerToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("profileId", ownerProfile, "name", name))))
                .andExpect(status().isCreated()));
        for (int i = 0; i < others.length; i += 2) {
            mvc.perform(post("/app/api/crews/join").header("Authorization", bearer(others[i]))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("profileId", others[i + 1], "code",
                            crew.get("inviteCode").asText())))).andExpect(status().isOk());
        }
    }

    // --- import -----------------------------------------------------------------------

    @Test
    void importDeduplicatesAndSkipsWhatDoesNotPass() throws Exception {
        Household h = household(true);
        String ext = "HK-" + UUID.randomUUID();
        List<Map<String, Object>> batch = List.of(
                item(ext, "run", at(6), 30, 5_000, line(5_000)),
                item(ext, "run", at(6), 30, 5_000, null),                       // same id twice in one batch
                item("short-" + UUID.randomUUID(), "walk", at(8), 2, null, null), // < 3 min
                item("long-" + UUID.randomUUID(), "hike", at(1), 13 * 60, null, null), // > 12 h
                item("bad-type-" + UUID.randomUUID(), "swim", at(9), 20, null, null),
                item("future-" + UUID.randomUUID(), "ride", Instant.now().plusSeconds(3600), 20, null, null),
                item("", "gym", at(10), 40, null, null),
                item("gym-" + UUID.randomUUID(), "gym", at(10), 40, null, null));
        importItems(h.token(), h.adult(), batch).andExpect(status().isOk())
                .andExpect(jsonPath("$.imported").value(2))
                .andExpect(jsonPath("$.skipped").value(6));
        // Again: nothing new.
        importItems(h.token(), null, List.of(batch.get(0))).andExpect(jsonPath("$.imported").value(0))
                .andExpect(jsonPath("$.skipped").value(1));

        JsonNode mine = read(mvc.perform(get("/app/api/workouts").header("Authorization", bearer(h.token())))
                .andExpect(status().isOk()));
        assertThat(mine.get("items").size()).isEqualTo(2);
        assertThat(mine.get("nextBefore").isNull()).isTrue();
        JsonNode run = mine.at("/items/1");
        assertThat(run.get("type").asText()).isEqualTo("run");
        assertThat(run.get("source").asText()).isEqualTo("healthkit");
        assertThat(run.get("avgHeartRate").asInt()).isEqualTo(143);
        assertThat(run.get("isMine").asBoolean()).isTrue();
        assertThat(run.at("/participants/0/profileId").asText()).isEqualTo(h.adult());
        assertThat(run.get("route").asText()).isEqualTo(line(5_000)); // own household: full route
        assertThat(run.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "type", "source", "startedAt",
                "endedAt", "durationSec", "movingSec", "distanceM", "elevationGainM", "avgHeartRate", "calories",
                "title", "route", "participants", "photos", "reactions", "myReactions", "isMine");

        // A deleted import is never imported again.
        mvc.perform(delete("/app/api/workouts/" + run.get("id").asText()).header("Authorization", bearer(h.token())))
                .andExpect(status().isNoContent());
        importItems(h.token(), h.adult(), List.of(batch.get(0))).andExpect(jsonPath("$.imported").value(0));
        assertThat(workouts.findById(run.get("id").asText()).orElseThrow().getRoute()).isNull(); // only dedup stays

        // Only my own adult profile; without one 409; too big batches 400.
        importItems(h.token(), h.child(), List.of(batch.get(7))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_PROFILE"));
        String noAdult = signIn(uniqueEmail());
        createProfile(noAdult, "kindergarten", "Ema", "owl", null);
        importItems(noAdult, null, List.of(batch.get(7))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADULT_PROFILE_REQUIRED"));
        List<Map<String, Object>> tooMany = new ArrayList<>();
        for (int i = 0; i < 101; i++) {
            tooMany.add(item("x" + i, "walk", at(5), 10, null, null));
        }
        importItems(h.token(), h.adult(), tooMany).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("TOO_MANY_ITEMS"));
        // Health Connect source is stored as such.
        mvc.perform(post("/app/api/workouts/import").header("Authorization", bearer(h.token()))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "source", "health_connect", "items", List.of(item("hc-" + UUID.randomUUID(), "walk", at(11), 15, null, null))))))
                .andExpect(jsonPath("$.imported").value(1));
        assertThat(read(mvc.perform(get("/app/api/workouts").header("Authorization", bearer(h.token()))))
                .at("/items/0/source").asText()).isEqualTo("health_connect");
    }

    @Test
    void theSameWorkoutFromTwoSourcesIsKeptOnce() throws Exception {
        Household h = household(true);
        String recorded = read(record(h.token(), List.of(h.adult()), "run", at(7), 30, 5_000, line(5_000))
                .andExpect(status().isCreated())).get("id").asText();

        // The watch's copy of the run recorded in the app: skipped, the recording gains its heart rate.
        Map<String, Object> watch = item("watch-" + UUID.randomUUID(), "walk", at(7).plusSeconds(60), 31, 4_900, null);
        watch.put("calories", 410.0);
        importItems(h.token(), h.adult(), List.of(watch)).andExpect(jsonPath("$.imported").value(0))
                .andExpect(jsonPath("$.skipped").value(1));
        JsonNode run = read(getWorkout(h.token(), recorded));
        assertThat(run.get("source").asText()).isEqualTo("app");
        assertThat(run.get("type").asText()).isEqualTo("run");
        assertThat(run.get("route").asText()).isEqualTo(line(5_000));
        assertThat(run.get("avgHeartRate").asInt()).isEqualTo(143);
        assertThat(run.get("calories").asInt()).isEqualTo(410);
        importItems(h.token(), h.adult(), List.of(watch)).andExpect(jsonPath("$.skipped").value(1));
        assertThat(workouts.findById(recorded).orElseThrow().getExternalId()).isEqualTo(watch.get("externalId"));

        // Two copies in one batch (watch + another app writing to Health): the one with the route wins.
        Map<String, Object> plain = item("copy-" + UUID.randomUUID(), "ride", at(14), 60, 20_000, null);
        Map<String, Object> rich = item("rich-" + UUID.randomUUID(), "ride", at(14).plusSeconds(30), 59, 20_100,
                line(20_000));
        importItems(h.token(), h.adult(), List.of(plain, rich)).andExpect(jsonPath("$.imported").value(1))
                .andExpect(jsonPath("$.skipped").value(1));
        // Back to back is not a copy (5 of 30 min overlap); a child's workout doesn't block the adult's import.
        record(h.token(), List.of(h.child()), "walk", at(18), 30, null, null).andExpect(status().isCreated());
        importItems(h.token(), h.adult(), List.of(
                item("a-" + UUID.randomUUID(), "run", at(16), 30, null, null),
                item("b-" + UUID.randomUUID(), "run", at(16).plusSeconds(25 * 60), 30, null, null),
                item("c-" + UUID.randomUUID(), "walk", at(7).plusSeconds(600), 30, null, null), // the app's run
                item("d-" + UUID.randomUUID(), "walk", at(18), 30, null, null)))
                .andExpect(jsonPath("$.imported").value(3))
                .andExpect(jsonPath("$.skipped").value(1));

        List<String> rides = new ArrayList<>();
        for (JsonNode w : read(mvc.perform(get("/app/api/workouts").header("Authorization", bearer(h.token()))))
                .get("items")) {
            if (w.get("type").asText().equals("ride")) {
                rides.add(w.get("route").asText());
            }
        }
        assertThat(rides).containsExactly(line(20_000));
    }

    // --- recorded in the app, XP -------------------------------------------------------

    @Test
    void recordedWorkoutCountsForEveryParticipantWithXpCapsAndLevels() throws Exception {
        Household h = household(true);
        Household other = household(false);
        JsonNode w = read(record(h.token(), List.of(h.adult(), h.child()), "walk", at(7), 31, 2_000, null)
                .andExpect(status().isCreated()));
        assertThat(w.get("title").asText()).isEqualTo("Ranní běh");
        assertThat(w.get("source").asText()).isEqualTo("app");
        assertThat(w.get("participants").size()).isEqualTo(2);
        assertThat(w.at("/participants/0/xp").asInt()).isEqualTo(30); // moving 30.5 min → 30 XP
        assertThat(w.at("/participants/1/xp").asInt()).isEqualTo(30);
        assertThat(w.at("/participants/1/kind").asText()).isEqualTo("kindergarten");

        // 150 min → 120 (per workout), then the day's 240 run out.
        record(h.token(), List.of(h.adult()), "run", at(9), 150, null, null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.participants[0].xp").value(120));
        record(h.token(), List.of(h.adult()), "ride", at(12), 150, null, null)
                .andExpect(jsonPath("$.participants[0].xp").value(90));
        JsonNode adult = profile(h.token(), h.adult());
        assertThat(adult.get("xp").asInt()).isEqualTo(240);
        assertThat(adult.get("level").asInt()).isEqualTo(3); // floor(sqrt(240 / 50)) + 1
        assertThat(adult.get("nextLevelXp").asInt()).isEqualTo(450);
        assertThat(profile(h.token(), h.child()).get("xp").asInt()).isEqualTo(30);
        assertThat(profile(h.token(), h.child()).get("level").asInt()).isEqualTo(1);

        // Participants must be of the household; time limits apply.
        record(h.token(), List.of(other.adult()), "run", at(7), 20, null, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_PARTICIPANTS"));
        record(h.token(), List.of(), "run", at(7), 20, null, null).andExpect(status().isBadRequest());
        record(h.token(), List.of(h.adult()), "run", at(7), 2, null, null)
                .andExpect(jsonPath("$.error.code").value("INVALID_DURATION"));
        record(h.token(), List.of(h.adult()), "fly", at(7), 20, null, null)
                .andExpect(jsonPath("$.error.code").value("INVALID_TYPE"));
        record(h.token(), List.of(h.adult()), "run", at(7), 20, null, "!!!")
                .andExpect(jsonPath("$.error.code").value("INVALID_ROUTE"));

        // Edit title and type; only the own household.
        String id = w.get("id").asText();
        mvc.perform(patch("/app/api/workouts/" + id).header("Authorization", bearer(h.token()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"  Procházka  \",\"type\":\"hike\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Procházka"))
                .andExpect(jsonPath("$.type").value("hike"));
        mvc.perform(patch("/app/api/workouts/" + id).header("Authorization", bearer(other.token()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\"}")).andExpect(status().isNotFound());
        mvc.perform(delete("/app/api/workouts/" + id).header("Authorization", bearer(other.token())))
                .andExpect(status().isNotFound());

        // Paging by startedAt.
        JsonNode page = read(mvc.perform(get("/app/api/workouts").param("profileId", h.child())
                .header("Authorization", bearer(h.token()))));
        assertThat(page.get("items").size()).isEqualTo(1);
        JsonNode before = read(mvc.perform(get("/app/api/workouts").param("before", at(10).toString())
                .header("Authorization", bearer(h.token()))));
        assertThat(before.get("items").findValuesAsText("startedAt")).hasSize(2);
    }

    @Test
    void deletingAWorkoutTakesItsXpAwayAndRecalculatesChallenges() throws Exception {
        Household h = household(false);
        Challenge minutes = challenge(ChallengeType.WORKOUT_MINUTES, GoalKind.TOTAL, 10_000, null, null, 30);
        String first = recordId(h.token(), List.of(h.adult()), 150, null);
        record(h.token(), List.of(h.adult()), "run", at(9), 150, null, null);
        String third = read(record(h.token(), List.of(h.adult()), "run", at(14), 100, null, null)).get("id").asText();
        assertThat(profile(h.token(), h.adult()).get("xp").asInt()).isEqualTo(240);
        getWorkout(h.token(), third).andExpect(jsonPath("$.participants[0].xp").value(0));
        mvc.perform(get("/app/api/challenges/" + minutes.getId() + "/progress").param("profileId", h.adult())
                .header("Authorization", bearer(h.token()))).andExpect(jsonPath("$.current").value(397));

        mvc.perform(delete("/app/api/workouts/" + first).header("Authorization", bearer(h.token())))
                .andExpect(status().isNoContent());
        getWorkout(h.token(), first).andExpect(status().isNotFound());
        // The freed daily cap goes to the day's later workout.
        getWorkout(h.token(), third).andExpect(jsonPath("$.participants[0].xp").value(99));
        assertThat(profile(h.token(), h.adult()).get("xp").asInt()).isEqualTo(219);
        mvc.perform(get("/app/api/challenges/" + minutes.getId() + "/progress").param("profileId", h.adult())
                .header("Authorization", bearer(h.token()))).andExpect(jsonPath("$.current").value(248));
    }

    // --- challenges from workouts ------------------------------------------------------

    @Test
    void workoutChallengesCompleteFromWorkoutsOfTheRightAudienceAndType() throws Exception {
        Household h = household(true);
        Challenge count = challenge(ChallengeType.WORKOUT_COUNT, GoalKind.TOTAL, 2, null, null, 20);
        count.setWorkoutTypes(EnumSet.of(WorkoutType.RUN));
        challenges.save(count);
        Challenge minutes = challenge(ChallengeType.WORKOUT_MINUTES, GoalKind.TOTAL, 60, null, null, 30);
        Challenge distance = challenge(ChallengeType.WORKOUT_DISTANCE, GoalKind.DAILY, null, 5_000, 1, 40);
        distance.setAudiences(EnumSet.of(ProfileKind.ADULT));
        challenges.save(distance);
        Challenge kids = challenge(ChallengeType.WORKOUT_COUNT, GoalKind.TOTAL, 1, null, null, 10);
        kids.setAudiences(EnumSet.of(ProfileKind.KINDERGARTEN, ProfileKind.SCHOOL));
        challenges.save(kids);

        // A walk with the child: not a run, 35 min (34.5 moving), 3 km.
        record(h.token(), List.of(h.adult(), h.child()), "walk", at(7), 35, 3_000, null).andExpect(status().isCreated());
        String progress = "/app/api/challenges/%s/progress";
        mvc.perform(get(progress.formatted(count.getId())).param("profileId", h.adult()).header("Authorization", bearer(h.token())))
                .andExpect(jsonPath("$.current").value(0)).andExpect(jsonPath("$.status").value("in_progress"));
        mvc.perform(get(progress.formatted(kids.getId())).param("profileId", h.child()).header("Authorization", bearer(h.token())))
                .andExpect(jsonPath("$.status").value("completed")).andExpect(jsonPath("$.profileId").value(h.child()));
        // The kids' challenge doesn't exist for the adult, the adults' one not for the child.
        mvc.perform(get(progress.formatted(kids.getId())).param("profileId", h.adult()).header("Authorization", bearer(h.token())))
                .andExpect(status().isNotFound());
        JsonNode childList = read(mvc.perform(get("/app/api/challenges").param("profileId", h.child())
                .header("Authorization", bearer(h.token()))));
        assertThat(childList.findValuesAsText("id")).contains(kids.getId(), count.getId()).doesNotContain(distance.getId());
        JsonNode adultList = read(mvc.perform(get("/app/api/challenges").param("profileId", h.adult())
                .header("Authorization", bearer(h.token()))));
        assertThat(adultList.findValuesAsText("id")).contains(distance.getId()).doesNotContain(kids.getId());
        for (JsonNode c : adultList) {
            if (c.get("id").asText().equals(count.getId())) {
                assertThat(c.get("type").asText()).isEqualTo("workout_count");
                assertThat(c.get("workoutTypes").toString()).isEqualTo("[\"run\"]");
                assertThat(c.get("audiences").size()).isEqualTo(3);
            }
            if (c.get("id").asText().equals(distance.getId())) {
                assertThat(c.get("audiences").toString()).isEqualTo("[\"adult\"]");
                assertThat(c.get("workoutTypes").isNull()).isTrue();
            }
        }

        // Two runs: count (runs only) completes; minutes 34 + 2×20 = 74 ≥ 60; one day with ≥ 5 km.
        importItems(h.token(), h.adult(), List.of(
                item("r1-" + UUID.randomUUID(), "run", at(15), 20, 2_500, null),
                item("r2-" + UUID.randomUUID(), "run", at(17), 20, 2_500, null))).andExpect(jsonPath("$.imported").value(2));
        for (Challenge c : List.of(count, minutes, distance)) {
            mvc.perform(get(progress.formatted(c.getId())).param("profileId", h.adult()).header("Authorization", bearer(h.token())))
                    .andExpect(jsonPath("$.status").value("completed"));
        }
        mvc.perform(get(progress.formatted(distance.getId())).param("profileId", h.adult()).header("Authorization", bearer(h.token())))
                .andExpect(jsonPath("$.completedDays").value(1)).andExpect(jsonPath("$.source").value("healthkit"));
        mvc.perform(get("/app/api/points").param("profileId", h.adult()).header("Authorization", bearer(h.token())))
                .andExpect(jsonPath("$.balance").value(90));
        mvc.perform(get("/app/api/points").param("profileId", h.child()).header("Authorization", bearer(h.token())))
                .andExpect(jsonPath("$.balance").value(10));
        // Workout XP (34 moving minutes + 20 + 20) + 3 challenges × 50.
        assertThat(profile(h.token(), h.adult()).get("xp").asInt()).isEqualTo(74 + 150);
        assertThat(profile(h.token(), h.child()).get("xp").asInt()).isEqualTo(34 + 50);
    }

    // --- visibility, route privacy, feed ------------------------------------------------

    @Test
    void visibilityFollowsSharedCrewsAndRoutesAreTrimmedForOthers() throws Exception {
        Household a = household(true);
        Household b = household(false);
        Household stranger = household(false);
        crew(a.token(), a.adult(), b.token(), b.adult());

        String longRoute = line(3_000);
        String adultRun = recordId(a.token(), List.of(a.adult()), 30, longRoute);
        String shortRun = recordId(a.token(), List.of(a.adult()), 20, line(800));
        String childWalk = recordId(a.token(), List.of(a.child()), 20, longRoute);
        String together = recordId(a.token(), List.of(a.adult(), a.child()), 20, longRoute);
        String bOwn = recordId(b.token(), List.of(b.adult()), 20, null);

        // Household: everything, full routes.
        getWorkout(a.token(), childWalk).andExpect(status().isOk()).andExpect(jsonPath("$.route").value(longRoute));
        getWorkout(a.token(), shortRun).andExpect(jsonPath("$.route").value(line(800)));

        // Crew-mate of the adult: the adult's workouts, route without 300 m at both ends.
        JsonNode seen = read(getWorkout(b.token(), adultRun).andExpect(status().isOk()));
        assertThat(seen.get("isMine").asBoolean()).isFalse();
        List<Point> trimmed = Polyline.decode(seen.get("route").asText());
        List<Point> full = Polyline.decode(longRoute);
        assertThat(Polyline.length(trimmed)).isCloseTo(Polyline.length(full) - 600, within(2.0));
        assertThat(Polyline.distance(full.get(0), trimmed.get(0))).isCloseTo(300, within(2.0));
        assertThat(Polyline.distance(full.get(full.size() - 1), trimmed.get(trimmed.size() - 1))).isCloseTo(300, within(2.0));
        getWorkout(b.token(), shortRun).andExpect(status().isOk()).andExpect(jsonPath("$.route").isEmpty()); // < 1 km
        getWorkout(b.token(), together).andExpect(status().isOk()).andExpect(jsonPath("$.route").isEmpty()); // a child took part
        getWorkout(b.token(), childWalk).andExpect(status().isNotFound()); // the child isn't in B's crews
        getWorkout(stranger.token(), adultRun).andExpect(status().isNotFound());
        getWorkout(stranger.token(), UUID.randomUUID().toString()).andExpect(status().isNotFound());

        // Once the child is in a crew with B, B sees its workout, but never its route.
        crew(a.token(), a.child(), b.token(), b.adult());
        getWorkout(b.token(), childWalk).andExpect(status().isOk()).andExpect(jsonPath("$.route").isEmpty());

        // Feed: own and the crews', newest first.
        JsonNode feed = read(mvc.perform(get("/app/api/feed").header("Authorization", bearer(b.token())))
                .andExpect(status().isOk()));
        assertThat(feed.get("items").findValuesAsText("id")).contains(adultRun, shortRun, together, childWalk, bOwn);
        assertThat(feed.get("nextBefore").isNull()).isTrue();
        JsonNode strangerFeed = read(mvc.perform(get("/app/api/feed").header("Authorization", bearer(stranger.token()))));
        assertThat(strangerFeed.get("items").findValuesAsText("id")).doesNotContain(adultRun);
    }

    @Test
    void feedPagesByStartedAt() throws Exception {
        Household h = household(false);
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            items.add(item("p" + i + "-" + UUID.randomUUID(), "walk", at(0).plusSeconds(i * 600L), 5, null, null));
        }
        importItems(h.token(), h.adult(), items).andExpect(jsonPath("$.imported").value(25));
        JsonNode page1 = read(mvc.perform(get("/app/api/feed").header("Authorization", bearer(h.token()))));
        assertThat(page1.get("items").size()).isEqualTo(20);
        String next = page1.get("nextBefore").asText();
        assertThat(next).isEqualTo(page1.at("/items/19/startedAt").asText());
        JsonNode page2 = read(mvc.perform(get("/app/api/feed").param("before", next).header("Authorization", bearer(h.token()))));
        assertThat(page2.get("items").size()).isEqualTo(5);
        assertThat(page2.get("nextBefore").isNull()).isTrue();
    }

    // --- reactions -----------------------------------------------------------------------

    @Test
    void reactionsAreIdempotent() throws Exception {
        Household a = household(true);
        Household b = household(false);
        Household stranger = household(false);
        crew(a.token(), a.adult(), b.token(), b.adult());
        String run = recordId(a.token(), List.of(a.adult()), 30, null);
        String url = "/app/api/workouts/" + run + "/reactions/";
        String body = "{\"profileId\":\"" + b.adult() + "\"}";

        for (int i = 0; i < 2; i++) {
            mvc.perform(put(url + "fire").header("Authorization", bearer(b.token()))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent());
        }
        mvc.perform(put(url + "clap").header("Authorization", bearer(b.token()))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent());
        mvc.perform(put(url + "strong").header("Authorization", bearer(a.token()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"profileId\":\"" + a.child() + "\"}"))
                .andExpect(status().isNoContent());
        getWorkout(b.token(), run).andExpect(jsonPath("$.reactions.fire").value(1))
                .andExpect(jsonPath("$.reactions.clap").value(1))
                .andExpect(jsonPath("$.reactions.strong").value(1))
                .andExpect(jsonPath("$.myReactions.length()").value(2));
        getWorkout(a.token(), run).andExpect(jsonPath("$.myReactions[0]").value("strong"));

        for (int i = 0; i < 2; i++) {
            mvc.perform(delete(url + "fire").param("profileId", b.adult()).header("Authorization", bearer(b.token())))
                    .andExpect(status().isNoContent());
        }
        getWorkout(b.token(), run).andExpect(jsonPath("$.reactions.fire").value(0));

        mvc.perform(put(url + "love").header("Authorization", bearer(b.token()))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        // Someone else's profile can't react; strangers don't see the workout.
        mvc.perform(put(url + "fire").header("Authorization", bearer(b.token()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"profileId\":\"" + a.adult() + "\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("PROFILE_NOT_FOUND"));
        mvc.perform(put(url + "fire").header("Authorization", bearer(stranger.token()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"profileId\":\"" + stranger.adult() + "\"}"))
                .andExpect(status().isNotFound());
    }

    // --- photos ----------------------------------------------------------------------------

    /** A 3000×1000 JPEG with an EXIF block (orientation 6 = rotate 90°, plus GPS text). */
    private static byte[] jpegWithExif() throws Exception {
        BufferedImage img = new BufferedImage(3000, 1000, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 3000; x++) {
            img.setRGB(x, 10, 0xff0000);
        }
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", raw);
        byte[] jpeg = raw.toByteArray();
        // TIFF (big-endian): one IFD0 entry, Orientation = 6; then a fake GPS string the test looks for.
        ByteArrayOutputStream tiff = new ByteArrayOutputStream();
        tiff.writeBytes(new byte[]{'M', 'M', 0, 42, 0, 0, 0, 8});
        tiff.writeBytes(new byte[]{0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0, 0, 0});
        tiff.writeBytes("GPS 49.7384N 13.3736E".getBytes(StandardCharsets.US_ASCII));
        byte[] payload = tiff.toByteArray();
        int len = 2 + 6 + payload.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF);
        out.write(0xD8);
        out.write(0xFF);
        out.write(0xE1);
        out.write(len >> 8);
        out.write(len & 0xff);
        out.writeBytes("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(payload);
        // ImageIO writes a JFIF APP0 right after SOI; phones write Exif APP1 instead, so drop APP0.
        int skip = 2;
        if ((jpeg[2] & 0xff) == 0xFF && (jpeg[3] & 0xff) == 0xE0) {
            skip += 2 + (((jpeg[4] & 0xff) << 8) | (jpeg[5] & 0xff));
        }
        out.write(jpeg, skip, jpeg.length - skip);
        return out.toByteArray();
    }

    private ResultActions upload(String token, String workoutId, byte[] bytes) throws Exception {
        return mvc.perform(multipart("/app/api/workouts/" + workoutId + "/photos")
                .file(new MockMultipartFile("file", "IMG_0001.jpg", "image/jpeg", bytes))
                .header("Authorization", bearer(token)));
    }

    @Test
    void photosAreAdultOnlyMaxFourAndLoseTheirExif() throws Exception {
        Household a = household(true);
        Household b = household(false);
        crew(a.token(), a.adult(), b.token(), b.adult());
        String run = recordId(a.token(), List.of(a.adult(), a.child()), 30, null);
        String childOnly = recordId(a.token(), List.of(a.child()), 30, null);
        byte[] original = jpegWithExif();
        assertThat(new String(original, StandardCharsets.ISO_8859_1)).contains("Exif").contains("GPS 49.7384N");

        upload(a.token(), childOnly, original).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PHOTOS_ADULT_ONLY"));
        upload(b.token(), run, original).andExpect(status().isNotFound());
        upload(a.token(), run, "not an image".getBytes()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("UNSUPPORTED_IMAGE"));

        JsonNode photo = read(upload(a.token(), run, original).andExpect(status().isCreated()));
        assertThat(photo.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "url");
        String url = photo.get("url").asText();
        Path file = Path.of(photoDir).resolve(photos.findById(photo.get("id").asText()).orElseThrow().getFileName());
        byte[] stored = Files.readAllBytes(file);
        String text = new String(stored, StandardCharsets.ISO_8859_1);
        assertThat(text).doesNotContain("Exif").doesNotContain("GPS 49.7384N");
        BufferedImage out = ImageIO.read(new ByteArrayInputStream(stored));
        // Rotated upright (orientation 6) and scaled to 2048 px on the longer side.
        assertThat(out.getWidth()).isEqualTo(683);
        assertThat(out.getHeight()).isEqualTo(2048);

        // Private: only the signed URL from the API loads it, without a session; anything else is 404.
        assertThat(url).startsWith("http://localhost/app/photos/" + photo.get("id").asText() + ".jpg?e=");
        assertThat(mvc.perform(get(path(url))).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Cache-Control", "max-age=21600, private"))
                .andReturn().getResponse().getContentAsByteArray()).isEqualTo(stored);
        mvc.perform(get(path(url) + "x")).andExpect(status().isNotFound());
        mvc.perform(get(path(url).replaceAll("e=(\\d+)", "e=99$1"))).andExpect(status().isNotFound());
        mvc.perform(get(path(url) + "&a=1")).andExpect(status().isNotFound());
        mvc.perform(get("/app/photos/" + photo.get("id").asText() + ".jpg")).andExpect(status().isNotFound());
        mvc.perform(get("/media/" + file.getFileName())).andExpect(status().isNotFound());
        assertThat(read(getWorkout(b.token(), run)).at("/photos/0/url").asText()).isEqualTo(url); // stable for caching

        for (int i = 0; i < 3; i++) {
            upload(a.token(), run, original).andExpect(status().isCreated());
        }
        upload(a.token(), run, original).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("TOO_MANY_PHOTOS"));
        getWorkout(b.token(), run).andExpect(jsonPath("$.photos.length()").value(4));

        mvc.perform(delete("/app/api/workouts/" + run + "/photos/" + photo.get("id").asText())
                .header("Authorization", bearer(b.token()))).andExpect(status().isNotFound());
        mvc.perform(delete("/app/api/workouts/" + run + "/photos/" + photo.get("id").asText())
                .header("Authorization", bearer(a.token()))).andExpect(status().isNoContent());
        assertThat(Files.exists(file)).isFalse();
        mvc.perform(get(path(url))).andExpect(status().isNotFound());
        getWorkout(a.token(), run).andExpect(jsonPath("$.photos.length()").value(3));
    }

    /** The path and query of an absolute URL, for MockMvc. */
    private static String path(String url) {
        return url.substring(url.indexOf("/app/photos/"));
    }

    // --- reports and admin ------------------------------------------------------------------

    @Test
    void reportsGoToTheAdminWhoRemovesOrDismisses() throws Exception {
        Household a = household(false);
        Household b = household(false);
        Household stranger = household(false);
        crew(a.token(), a.adult(), b.token(), b.adult());
        String run = recordId(a.token(), List.of(a.adult()), 30, line(2_000));
        JsonNode uploaded = read(upload(a.token(), run, jpegWithExif()));
        String photoId = uploaded.get("id").asText();
        String jwt = bearer(adminJwt());

        postJson("/app/api/reports", Map.of("workoutId", run, "reason", "inappropriate"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/app/api/reports").header("Authorization", bearer(stranger.token()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "workoutId", run, "reason", "spam")))).andExpect(status().isNotFound());
        mvc.perform(post("/app/api/reports").header("Authorization", bearer(b.token()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "workoutId", run, "reason", "rude")))).andExpect(status().isBadRequest());
        mvc.perform(post("/app/api/reports").header("Authorization", bearer(b.token()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "workoutId", run, "photoId", photoId, "reason", "privacy", "note", "Je vidět dům"))))
                .andExpect(status().isNoContent());
        mvc.perform(post("/app/api/reports").header("Authorization", bearer(b.token()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "workoutId", run, "reason", "spam")))).andExpect(status().isNoContent());

        JsonNode queue = read(mvc.perform(get("/admin/api/family-app/reports").header("Authorization", jwt))
                .andExpect(status().isOk()));
        String photoReport = null;
        String adminPhotoUrl = null;
        String workoutReport = null;
        for (JsonNode r : queue.get("items")) {
            if (run.equals(r.get("workoutId").asText())) {
                if (r.get("photoId").isNull()) {
                    workoutReport = r.get("id").asText();
                } else {
                    photoReport = r.get("id").asText();
                    assertThat(r.get("reason").asText()).isEqualTo("privacy");
                    assertThat(r.get("note").asText()).isEqualTo("Je vidět dům");
                    adminPhotoUrl = r.get("photoUrl").asText();
                    assertThat(adminPhotoUrl).contains("&a=1&s=");
                    assertThat(r.get("participants").toString()).contains("Táta");
                }
            }
        }
        assertThat(photoReport).isNotNull();
        assertThat(workoutReport).isNotNull();
        long openBefore = read(mvc.perform(get("/admin/api/family-app/stats").header("Authorization", jwt)))
                .get("openReports").asLong();
        assertThat(openBefore).isGreaterThanOrEqualTo(2);

        // Photo removed: hidden for everyone, the workout stays.
        mvc.perform(post("/admin/api/family-app/reports/" + photoReport + "/remove").header("Authorization", jwt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("removed"))
                .andExpect(jsonPath("$.resolvedByName").value("Owner"));
        getWorkout(a.token(), run).andExpect(status().isOk()).andExpect(jsonPath("$.photos.length()").value(0));
        mvc.perform(get(path(uploaded.get("url").asText()))).andExpect(status().isNotFound());
        mvc.perform(get(path(adminPhotoUrl))).andExpect(status().isOk()); // the admin still sees what was removed
        mvc.perform(post("/admin/api/family-app/reports/" + photoReport + "/dismiss").header("Authorization", jwt))
                .andExpect(status().isConflict());

        // Dismissed: nothing changes; a new report then removes the whole workout.
        mvc.perform(post("/admin/api/family-app/reports/" + workoutReport + "/dismiss").header("Authorization", jwt))
                .andExpect(jsonPath("$.status").value("dismissed"));
        getWorkout(b.token(), run).andExpect(status().isOk());
        mvc.perform(post("/app/api/reports").header("Authorization", bearer(b.token()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "workoutId", run, "reason", "other")))).andExpect(status().isNoContent());
        String again = reports.findByWorkoutIdOrderByCreatedAtDesc(run).get(0).getId();
        mvc.perform(post("/admin/api/family-app/reports/" + again + "/remove").header("Authorization", jwt))
                .andExpect(status().isOk());
        getWorkout(b.token(), run).andExpect(status().isNotFound());
        getWorkout(a.token(), run).andExpect(status().isNotFound());
        assertThat(profile(a.token(), a.adult()).get("xp").asInt()).isZero();

        // Admin "Tréninky": list, detail with the full route, filters, delete.
        String other = recordId(a.token(), List.of(a.adult()), 40, line(2_000));
        JsonNode list = read(mvc.perform(get("/admin/api/family-app/workouts").param("type", "run")
                .param("source", "app").header("Authorization", jwt)).andExpect(status().isOk()));
        assertThat(list.get("items").findValuesAsText("id")).contains(other).doesNotContain(run);
        JsonNode deleted = read(mvc.perform(get("/admin/api/family-app/workouts").param("deleted", "true")
                .header("Authorization", jwt)));
        assertThat(deleted.get("items").findValuesAsText("id")).contains(run);
        mvc.perform(get("/admin/api/family-app/workouts/" + other).header("Authorization", jwt))
                .andExpect(jsonPath("$.route").value(line(2_000)))
                .andExpect(jsonPath("$.routeBbox.length()").value(4))
                .andExpect(jsonPath("$.participants[0].xp").value(39));
        mvc.perform(delete("/admin/api/family-app/workouts/" + other).header("Authorization", jwt))
                .andExpect(status().isNoContent());
        getWorkout(a.token(), other).andExpect(status().isNotFound());
        mvc.perform(get("/admin/api/family-app/reports").header("Authorization", bearer(a.token())))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(401, 403));
    }

    // --- account deletion ----------------------------------------------------------------

    @Test
    void deletingTheAccountRemovesWorkoutsPhotosReactionsAndReports() throws Exception {
        Household a = household(true);
        Household b = household(false);
        crew(a.token(), a.adult(), b.token(), b.adult());
        String run = recordId(a.token(), List.of(a.adult(), a.child()), 30, null);
        String photoId = read(upload(a.token(), run, jpegWithExif())).get("id").asText();
        Path file = Path.of(photoDir).resolve(photos.findById(photoId).orElseThrow().getFileName());
        assertThat(Files.exists(file)).isTrue();
        String bRun = recordId(b.token(), List.of(b.adult()), 30, null);
        mvc.perform(put("/app/api/workouts/" + bRun + "/reactions/fire").header("Authorization", bearer(a.token()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"profileId\":\"" + a.adult() + "\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/app/api/reports").header("Authorization", bearer(a.token()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "workoutId", bRun, "reason", "spam")))).andExpect(status().isNoContent());
        mvc.perform(post("/app/api/reports").header("Authorization", bearer(b.token()))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "workoutId", run, "reason", "spam")))).andExpect(status().isNoContent());

        mvc.perform(delete("/app/api/me").header("Authorization", bearer(a.token()))).andExpect(status().isNoContent());

        assertThat(workouts.existsById(run)).isFalse();
        assertThat(photos.existsById(photoId)).isFalse();
        assertThat(Files.exists(file)).isFalse();
        assertThat(reports.findByWorkoutIdOrderByCreatedAtDesc(run)).isEmpty();
        assertThat(reports.findByWorkoutIdOrderByCreatedAtDesc(bRun)).isEmpty(); // filed by the deleted parent
        getWorkout(b.token(), bRun).andExpect(jsonPath("$.reactions.fire").value(0));
        assertThat(workouts.findByFamilyId(a.familyId())).isEmpty();
    }

    @Test
    void deletingAWorkoutErasesItsPhotosAndRoute() throws Exception {
        Household a = household(false);
        String run = recordId(a.token(), List.of(a.adult()), 30, line(2_000));
        JsonNode photo = read(upload(a.token(), run, jpegWithExif()).andExpect(status().isCreated()));
        Path file = Path.of(photoDir).resolve(photos.findById(photo.get("id").asText()).orElseThrow().getFileName());
        mvc.perform(delete("/app/api/workouts/" + run).header("Authorization", bearer(a.token())))
                .andExpect(status().isNoContent());
        assertThat(Files.exists(file)).isFalse();
        assertThat(photos.findByWorkoutIdIn(List.of(run))).isEmpty();
        var gone = workouts.findById(run).orElseThrow();
        assertThat(gone.getRoute()).isNull();
        assertThat(gone.getRouteBbox()).isNull();
        assertThat(gone.getTitle()).isNull();
        mvc.perform(get(path(photo.get("url").asText()))).andExpect(status().isNotFound());
    }

    @Test
    void deletingTheLastParticipantProfileSoftDeletesItsWorkouts() throws Exception {
        Household a = household(true);
        String childWalk = recordId(a.token(), List.of(a.child()), 30, null);
        String together = recordId(a.token(), List.of(a.adult(), a.child()), 30, null);
        mvc.perform(delete("/app/api/me/profiles/" + a.child()).header("Authorization", bearer(a.token())))
                .andExpect(status().isNoContent());
        getWorkout(a.token(), childWalk).andExpect(status().isNotFound());
        assertThat(workouts.findById(childWalk).orElseThrow().getDeletedAt()).isNotNull();
        getWorkout(a.token(), together).andExpect(status().isOk()).andExpect(jsonPath("$.participants.length()").value(1));
    }
}
