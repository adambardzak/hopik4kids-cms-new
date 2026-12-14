package cz.hopik4kids.cms.familyapp;

import cz.hopik4kids.cms.familyapp.domain.AppPushToken;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeStatus;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.domain.Reward;
import cz.hopik4kids.cms.familyapp.domain.RewardStatus;
import cz.hopik4kids.cms.familyapp.domain.RewardType;
import cz.hopik4kids.cms.familyapp.push.ChallengeAnnouncer;
import cz.hopik4kids.cms.familyapp.push.ExpoPushMessage;
import cz.hopik4kids.cms.familyapp.push.ExpoPushTicket;
import cz.hopik4kids.cms.familyapp.push.ExpoPushTransport;
import cz.hopik4kids.cms.familyapp.push.PickupReminderJob;
import cz.hopik4kids.cms.familyapp.repository.AppPushTokenRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Expo push with the HTTP transport mocked (no network): batching, dead tokens, triggers, failures. */
@TestPropertySource(properties = {"app.family.push.enabled=true", "app.family.push.async=false"})
class PushTest extends ChallengeTestSupport {

    @MockitoBean ExpoPushTransport transport;
    @Autowired AppPushTokenRepository tokens;
    @Autowired ChallengeAnnouncer announcer;
    @Autowired PickupReminderJob reminders;
    @Autowired RedemptionRepository redemptions;
    @Autowired RewardRepository rewards;

    private final List<List<ExpoPushMessage>> sent = new ArrayList<>();

    @BeforeEach
    void mockExpo() throws Exception {
        sent.clear();
        when(transport.send(anyList())).thenAnswer(inv -> {
            List<ExpoPushMessage> batch = List.copyOf(inv.getArgument(0));
            sent.add(batch);
            return batch.stream().map(m -> m.to().startsWith("ExponentPushToken[dead")
                    ? new ExpoPushTicket("error", null, "not registered", Map.of("error", "DeviceNotRegistered"))
                    : new ExpoPushTicket("ok", UUID.randomUUID().toString(), null, null)).toList();
        });
    }

    private String parentId(String token) throws Exception {
        return read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))).at("/parent/id").asText();
    }

    private void addTokens(String parentId, String prefix, int n) {
        List<AppPushToken> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            AppPushToken t = new AppPushToken();
            t.setParentId(parentId);
            t.setToken("ExponentPushToken[" + prefix + "-" + UUID.randomUUID() + "]");
            t.setPlatform("ios");
            list.add(t);
        }
        tokens.saveAll(list);
    }

    private Challenge draft(int startOffsetDays) {
        Challenge c = challenge(ChallengeType.STEPS, GoalKind.TOTAL, 10_000, null, null, 30,
                today.plusDays(startOffsetDays), today.plusDays(startOffsetDays + 6));
        c.setStatus(ChallengeStatus.DRAFT);
        return challenges.save(c);
    }

    private void publish(Challenge c) throws Exception {
        mvc.perform(post("/admin/api/family-app/challenges/" + c.getId() + "/publish")
                .header("Authorization", bearer(adminJwt()))).andExpect(status().isOk());
    }

    @Test
    void publishingARunningChallengeNotifiesEveryoneInBatchesAndDropsDeadTokens() throws Exception {
        String parent = parentId(signIn(uniqueEmail()));
        addTokens(parent, "live", 205);
        addTokens(parent, "dead", 3);
        long total = tokens.count();

        Challenge c = draft(0);
        publish(c);

        assertThat(sent).hasSize((int) Math.ceil(total / 100.0));
        assertThat(sent).allMatch(b -> b.size() <= 100);
        assertThat(sent.stream().mapToInt(List::size).sum()).isEqualTo((int) total);
        ExpoPushMessage m = sent.get(0).get(0);
        assertThat(m.title()).isEqualTo("Nová výzva: " + c.getTitle());
        assertThat(m.channelId()).isEqualTo("challenges");
        assertThat(m.data()).containsEntry("url", "/challenges/" + c.getId());

        assertThat(tokens.findAll()).noneMatch(t -> t.getToken().startsWith("ExponentPushToken[dead"));
        assertThat(tokens.count()).isEqualTo(total - 3);
        assertThat(challenges.findById(c.getId()).orElseThrow().getAnnouncedAt()).isNotNull();

        // The morning job doesn't announce it again.
        sent.clear();
        assertThat(announcer.announceDue(Instant.now())).isZero();
        assertThat(sent).isEmpty();
    }

    @Test
    void futureChallengeIsAnnouncedByTheMorningJobOnce() throws Exception {
        addTokens(parentId(signIn(uniqueEmail())), "live", 2);
        Challenge c = draft(1);
        publish(c);
        assertThat(sent).isEmpty();

        Instant tomorrow = Instant.now().plus(Duration.ofDays(1));
        assertThat(announcer.announceDue(tomorrow)).isEqualTo(1);
        assertThat(sent).isNotEmpty();
        assertThat(announcer.announceDue(tomorrow)).isZero();
    }

    @Test
    void transportFailureNeverBreaksThePublish() throws Exception {
        addTokens(parentId(signIn(uniqueEmail())), "live", 1);
        when(transport.send(anyList())).thenThrow(new java.io.IOException("Expo down"));
        Challenge c = draft(0);
        publish(c);
        assertThat(challenges.findById(c.getId()).orElseThrow().getStatus()).isEqualTo(ChallengeStatus.PUBLISHED);
    }

    @Test
    void pickupReminderGoesOnceToTheFamily() throws Exception {
        String token = signIn(uniqueEmail());
        String parent = parentId(token);
        String familyId = read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))).at("/family/id").asText();
        mvc.perform(post("/app/api/push-tokens").header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"ExponentPushToken[mine-" + parent + "]\",\"platform\":\"android\"}"));
        Reward r = new Reward();
        r.setType(RewardType.PHYSICAL);
        r.setTitle("Ponožky Hopík");
        r.setPricePoints(10);
        r.setStatus(RewardStatus.PUBLISHED);
        r = rewards.save(r);
        Redemption soon = new Redemption();
        soon.setRewardId(r.getId());
        soon.setFamilyId(familyId);
        soon.setStatus(RedemptionStatus.PENDING_PICKUP);
        soon.setPointsSpent(10);
        soon.setPickupDeadline(Instant.now().plus(Duration.ofDays(1)));
        soon = redemptions.save(soon);
        Redemption later = new Redemption();
        later.setRewardId(r.getId());
        later.setFamilyId(familyId);
        later.setStatus(RedemptionStatus.PENDING_PICKUP);
        later.setPointsSpent(10);
        later.setPickupDeadline(Instant.now().plus(Duration.ofDays(10)));
        later = redemptions.save(later);

        assertThat(reminders.remind(Instant.now())).isGreaterThanOrEqualTo(1);
        List<ExpoPushMessage> mine = sent.stream().flatMap(List::stream)
                .filter(m -> m.to().equals("ExponentPushToken[mine-" + parent + "]")).toList();
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).title()).isEqualTo("Vyzvedněte si odměnu");
        assertThat(mine.get(0).body()).startsWith("Ponožky Hopík na vás čeká");
        assertThat(mine.get(0).channelId()).isEqualTo("rewards");
        assertThat(mine.get(0).data()).containsEntry("url", "/rewards/redemptions");
        assertThat(redemptions.findById(soon.getId()).orElseThrow().getReminderSentAt()).isNotNull();
        assertThat(redemptions.findById(later.getId()).orElseThrow().getReminderSentAt()).isNull();

        assertThat(reminders.remind(Instant.now())).isZero();
    }
}
