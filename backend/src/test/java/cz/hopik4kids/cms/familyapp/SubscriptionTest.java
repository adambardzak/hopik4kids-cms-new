package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.domain.SubscriptionEvent;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.SubscriptionEventRepository;
import cz.hopik4kids.cms.familyapp.service.FamilyTime;
import cz.hopik4kids.cms.usersrbac.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Subscriptions with the paywall on: RevenueCat webhook, access rule, admin free access (docs/family-app.md §10). */
@TestPropertySource(properties = {
        "app.family.premium.enabled=true",
        "app.family.premium.revenuecat-webhook-secret=test-webhook-secret"
})
class SubscriptionTest extends FamilyAppTestBase {

    private static final String WEBHOOK = "/app/api/subscriptions/revenuecat";
    private static final String SECRET = "Bearer test-webhook-secret";

    @Autowired SubscriptionEventRepository events;
    @Autowired AppFamilyRepository families;
    @Autowired AuditLogRepository auditLog;

    record Family(String id, String token) {
    }

    private Family newFamily() throws Exception {
        String token = signIn(uniqueEmail());
        JsonNode me = read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token))));
        return new Family(me.at("/family/id").asText(), token);
    }

    private JsonNode subscription(Family f) throws Exception {
        return read(mvc.perform(get("/app/api/me").header("Authorization", bearer(f.token())))
                .andExpect(status().isOk())).at("/family/subscription");
    }

    private static Map<String, Object> event(String type, String appUserId, Instant expiresAt) {
        Map<String, Object> e = new HashMap<>();
        e.put("id", UUID.randomUUID().toString());
        e.put("type", type);
        e.put("app_user_id", appUserId);
        e.put("original_app_user_id", appUserId);
        e.put("aliases", List.of(appUserId));
        e.put("product_id", "hopik_family_monthly");
        e.put("store", "APP_STORE");
        e.put("environment", "SANDBOX");
        e.put("expiration_at_ms", expiresAt == null ? null : expiresAt.toEpochMilli());
        return e;
    }

    private ResultActions deliver(Map<String, Object> event, String authorization) throws Exception {
        var req = post(WEBHOOK).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("api_version", "1.0", "event", event)));
        return mvc.perform(authorization == null ? req : req.header("Authorization", authorization));
    }

    private ResultActions deliver(Map<String, Object> event) throws Exception {
        return deliver(event, SECRET).andExpect(status().isOk());
    }

    private ResultActions setPremium(String familyId, String until, String note) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("until", until);
        body.put("note", note);
        return mvc.perform(put("/admin/api/family-app/families/" + familyId + "/premium")
                .header("Authorization", bearer(adminJwt())).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    @Test
    void webhookRequiresTheSecret() throws Exception {
        Family f = newFamily();
        Instant exp = Instant.now().plus(30, ChronoUnit.DAYS);
        deliver(event("INITIAL_PURCHASE", f.id(), exp), null).andExpect(status().isUnauthorized());
        deliver(event("INITIAL_PURCHASE", f.id(), exp), "Bearer wrong").andExpect(status().isUnauthorized());
        deliver(event("INITIAL_PURCHASE", f.id(), exp), "test-webhook-secret").andExpect(status().isUnauthorized());
        // A family session token is no way in either.
        deliver(event("INITIAL_PURCHASE", f.id(), exp), bearer(f.token())).andExpect(status().isUnauthorized());
        assertThat(subscription(f).get("active").asBoolean()).isFalse();

        deliver(event("INITIAL_PURCHASE", f.id(), exp), SECRET).andExpect(status().isOk());
        assertThat(subscription(f).get("active").asBoolean()).isTrue();
    }

    @Test
    void withoutSubscriptionThereIsNoAccess() throws Exception {
        JsonNode s = subscription(newFamily());
        assertThat(s.get("required").asBoolean()).isTrue();
        assertThat(s.get("active").asBoolean()).isFalse();
        assertThat(s.get("until").isNull()).isTrue();
        assertThat(s.get("source").isNull()).isTrue();
    }

    @Test
    void purchaseActivatesAndDuplicatesAreIgnored() throws Exception {
        Family f = newFamily();
        Instant exp = Instant.now().plus(30, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS);
        Map<String, Object> purchase = event("INITIAL_PURCHASE", f.id(), exp);
        deliver(purchase);

        JsonNode s = subscription(f);
        assertThat(s.get("active").asBoolean()).isTrue();
        assertThat(s.get("required").asBoolean()).isTrue();
        assertThat(s.get("source").asText()).isEqualTo("store");
        assertThat(Instant.parse(s.get("until").asText())).isEqualTo(exp);

        // RevenueCat retries: same event id, nothing changes (even if the body differs).
        purchase.put("expiration_at_ms", Instant.now().minus(1, ChronoUnit.DAYS).toEpochMilli());
        deliver(purchase);
        assertThat(Instant.parse(subscription(f).get("until").asText())).isEqualTo(exp);
        assertThat(events.findTop10ByFamilyIdOrderByReceivedAtDesc(f.id())).hasSize(1);

        SubscriptionEvent stored = events.findByEventId((String) purchase.get("id")).orElseThrow();
        assertThat(stored.getType()).isEqualTo("INITIAL_PURCHASE");
        assertThat(stored.getProductId()).isEqualTo("hopik_family_monthly");
        assertThat(stored.getStore()).isEqualTo("APP_STORE");
        assertThat(stored.getEnvironment()).isEqualTo("SANDBOX");
        assertThat(stored.getExpiresAt()).isEqualTo(exp);
        assertThat(json.readTree(stored.getPayload()).at("/event/app_user_id").asText()).isEqualTo(f.id());

        Instant renewed = exp.plus(30, ChronoUnit.DAYS);
        deliver(event("RENEWAL", f.id(), renewed));
        assertThat(Instant.parse(subscription(f).get("until").asText())).isEqualTo(renewed);
    }

    @Test
    void cancellationKeepsAccessUntilExpiration() throws Exception {
        Family f = newFamily();
        Instant exp = Instant.now().plus(10, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS);
        deliver(event("INITIAL_PURCHASE", f.id(), exp));
        deliver(event("CANCELLATION", f.id(), exp));
        deliver(event("BILLING_ISSUE", f.id(), null));

        JsonNode s = subscription(f);
        assertThat(s.get("active").asBoolean()).isTrue();
        assertThat(Instant.parse(s.get("until").asText())).isEqualTo(exp);
        assertThat(events.findTop10ByFamilyIdOrderByReceivedAtDesc(f.id())).hasSize(3);
    }

    @Test
    void expirationEndsAccess() throws Exception {
        Family f = newFamily();
        deliver(event("INITIAL_PURCHASE", f.id(), Instant.now().plus(10, ChronoUnit.DAYS)));
        Instant expired = Instant.now().minus(1, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        deliver(event("EXPIRATION", f.id(), expired));

        JsonNode s = subscription(f);
        assertThat(s.get("active").asBoolean()).isFalse();
        assertThat(s.get("source").isNull()).isTrue();
        assertThat(Instant.parse(s.get("until").asText())).isEqualTo(expired);
    }

    @Test
    void manualGrantKeepsAccessAfterStoreExpiration() throws Exception {
        Family f = newFamily();
        LocalDate until = FamilyTime.today(Instant.now()).plusDays(30);
        long auditBefore = auditLog.count();

        setPremium(f.id(), FamilyTime.today(Instant.now()).minusDays(1).toString(), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_DATE"));
        setPremium(f.id(), until.toString(), "Školka platí za celou třídu")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.source").value("manual"))
                .andExpect(jsonPath("$.manualNote").value("Školka platí za celou třídu"));
        // Inclusive: free access lasts to the end of the picked Prague day.
        Instant manualUntil = families.findById(f.id()).orElseThrow().getPremiumManualUntil();
        assertThat(FamilyTime.today(manualUntil)).isEqualTo(until);
        assertThat(manualUntil.plusSeconds(1)).isEqualTo(FamilyTime.startOf(until.plusDays(1)));

        deliver(event("INITIAL_PURCHASE", f.id(), Instant.now().plus(5, ChronoUnit.DAYS)));
        deliver(event("EXPIRATION", f.id(), Instant.now().minus(1, ChronoUnit.MINUTES)));
        JsonNode s = subscription(f);
        assertThat(s.get("active").asBoolean()).isTrue();
        assertThat(s.get("source").asText()).isEqualTo("manual");
        assertThat(Instant.parse(s.get("until").asText())).isEqualTo(manualUntil);

        String jwt = bearer(adminJwt());
        JsonNode detail = read(mvc.perform(get("/admin/api/family-app/families/" + f.id()).header("Authorization", jwt))
                .andExpect(status().isOk()));
        assertThat(detail.at("/subscription/required").asBoolean()).isTrue();
        assertThat(detail.at("/subscription/source").asText()).isEqualTo("manual");
        assertThat(detail.at("/subscription/storeUntil").isNull()).isFalse();
        assertThat(detail.get("subscriptionEvents")).hasSize(2);
        assertThat(detail.at("/subscriptionEvents/0/type").asText()).isEqualTo("EXPIRATION");
        assertThat(detail.at("/subscriptionEvents/0/payload").isMissingNode()).isTrue();

        JsonNode list = read(mvc.perform(get("/admin/api/family-app/families").header("Authorization", jwt))
                .andExpect(status().isOk()));
        JsonNode row = null;
        for (JsonNode r : list.get("items")) {
            if (r.get("id").asText().equals(f.id())) {
                row = r;
            }
        }
        assertThat(row).isNotNull();
        assertThat(row.get("subscriptionActive").asBoolean()).isTrue();
        assertThat(row.get("subscriptionSource").asText()).isEqualTo("manual");

        JsonNode stats = read(mvc.perform(get("/admin/api/family-app/stats").header("Authorization", jwt)));
        assertThat(stats.get("subscriptionsRequired").asBoolean()).isTrue();
        assertThat(stats.get("manualGrantsActive").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(stats.has("storeSubscriptionsActive")).isTrue();

        // Revoke: the store already expired, so access ends.
        setPremium(f.id(), null, null).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        assertThat(subscription(f).get("active").asBoolean()).isFalse();
        assertThat(families.findById(f.id()).orElseThrow().getPremiumManualNote()).isNull();
        assertThat(auditLog.count() - auditBefore).isEqualTo(2);
    }

    @Test
    void unknownFamilyIsStoredAndAcknowledged() throws Exception {
        Map<String, Object> e = event("INITIAL_PURCHASE", UUID.randomUUID().toString(),
                Instant.now().plus(30, ChronoUnit.DAYS));
        deliver(e);
        SubscriptionEvent stored = events.findByEventId((String) e.get("id")).orElseThrow();
        assertThat(stored.getFamilyId()).isNull();

        Map<String, Object> test = event("TEST", "$RCAnonymousID:abc", null);
        deliver(test);
        assertThat(events.findByEventId((String) test.get("id"))).isPresent();
    }

    @Test
    void familyIsFoundThroughAliases() throws Exception {
        Family f = newFamily();
        Map<String, Object> e = event("INITIAL_PURCHASE", "$RCAnonymousID:abc", Instant.now().plus(30, ChronoUnit.DAYS));
        e.put("original_app_user_id", "$RCAnonymousID:abc");
        e.put("aliases", List.of("$RCAnonymousID:abc", f.id()));
        deliver(e);
        assertThat(subscription(f).get("active").asBoolean()).isTrue();
        assertThat(events.findByEventId((String) e.get("id")).orElseThrow().getFamilyId()).isEqualTo(f.id());
    }

    @Test
    void malformedEventIsRejected() throws Exception {
        mvc.perform(post(WEBHOOK).header("Authorization", SECRET).contentType(MediaType.APPLICATION_JSON)
                .content("{\"event\":{\"type\":\"RENEWAL\"}}")).andExpect(status().isBadRequest());
        mvc.perform(post(WEBHOOK).header("Authorization", SECRET).contentType(MediaType.APPLICATION_JSON)
                .content("nope")).andExpect(status().isBadRequest());
    }
}
