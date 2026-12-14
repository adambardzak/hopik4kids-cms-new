package cz.hopik4kids.cms.familyapp;

import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeStatus;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.repository.ChallengeRepository;
import cz.hopik4kids.cms.familyapp.service.FamilyTime;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Challenges are global, so each test starts with all earlier ones archived (they'd be evaluated too). */
abstract class ChallengeTestSupport extends FamilyAppTestBase {

    @Autowired protected ChallengeRepository challenges;

    protected LocalDate today;

    @BeforeEach
    void archiveEarlierChallenges() {
        today = FamilyTime.today(Instant.now());
        List<Challenge> all = new ArrayList<>(challenges.findAll());
        all.forEach(c -> c.setStatus(ChallengeStatus.ARCHIVED));
        challenges.saveAll(all);
    }

    /** Published challenge running from 3 days ago to 3 days ahead, grace until noon after the end. */
    protected Challenge challenge(ChallengeType type, GoalKind kind, Integer target, Integer dailyTarget,
                                  Integer requiredDays, int points) {
        return challenge(type, kind, target, dailyTarget, requiredDays, points, today.minusDays(3), today.plusDays(3));
    }

    protected Challenge challenge(ChallengeType type, GoalKind kind, Integer target, Integer dailyTarget,
                                  Integer requiredDays, int points, LocalDate startsOn, LocalDate endsOn) {
        Challenge c = new Challenge();
        c.setType(type);
        c.setGoalKind(kind);
        c.setTitle("Výzva " + type + " " + kind);
        c.setTarget(target);
        c.setDailyTarget(dailyTarget);
        c.setRequiredDays(requiredDays);
        c.setStartsOn(startsOn);
        c.setEndsOn(endsOn);
        c.setSyncGraceUntil(endsOn.plusDays(1).atTime(LocalTime.NOON).atZone(FamilyTime.ZONE).toInstant());
        c.setPoints(points);
        c.setStatus(ChallengeStatus.PUBLISHED);
        return challenges.save(c);
    }

    protected static Map<String, Object> day(LocalDate date, Number steps, Number meters) {
        return Map.of("date", date.toString(), "steps", steps, "distanceMeters", meters, "source", "healthkit");
    }

    protected ResultActions upload(String token, Object days) throws Exception {
        return mvc.perform(post("/app/api/activity").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(days)));
    }
}
