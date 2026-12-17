package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Defaults: paywall off (everyone has access) and no webhook secret (webhook answers 404). */
class SubscriptionDisabledTest extends FamilyAppTestBase {

    @Test
    void meReportsFullAccessWhenPaywallIsOff() throws Exception {
        String token = signIn(uniqueEmail());
        JsonNode family = read(mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())).get("family");
        // Existing fields stay as they were.
        assertThat(family.has("id")).isTrue();
        assertThat(family.has("parentIds")).isTrue();
        assertThat(family.has("childIds")).isTrue();
        assertThat(family.has("leaderboardOptIn")).isTrue();
        assertThat(family.has("publicNickname")).isTrue();

        JsonNode s = family.get("subscription");
        assertThat(s.get("active").asBoolean()).isTrue();
        assertThat(s.get("required").asBoolean()).isFalse();
        assertThat(s.get("until").isNull()).isTrue();
        assertThat(s.get("source").isNull()).isTrue();
    }

    @Test
    void webhookIsOffWithoutSecret() throws Exception {
        mvc.perform(post("/app/api/subscriptions/revenuecat").header("Authorization", "Bearer ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":{\"id\":\"e1\",\"type\":\"TEST\"}}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/app/api/subscriptions/revenuecat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":{\"id\":\"e1\",\"type\":\"TEST\"}}"))
                .andExpect(status().isNotFound());
    }
}
