package cz.hopik4kids.cms.familyapp.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.SubscriptionEvent;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.SubscriptionEventRepository;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * RevenueCat webhook (docs/family-app.md §10). The app logs into RevenueCat with the family id as
 * {@code app_user_id}, so both parents share one subscription. Every event is stored once (by
 * {@code event.id}); only some move {@code app_family.premium_store_until}. Unknown families and
 * unknown types are stored and acknowledged, because RevenueCat retries anything but 2xx.
 */
@Service
public class RevenueCatWebhookService {

    private static final Logger log = LoggerFactory.getLogger(RevenueCatWebhookService.class);

    /** Events whose {@code expiration_at_ms} is the new end of paid access. */
    static final Set<String> GRANTS = Set.of("INITIAL_PURCHASE", "RENEWAL", "UNCANCELLATION", "PRODUCT_CHANGE",
            "NON_RENEWING_PURCHASE", "SUBSCRIPTION_EXTENDED", "TEMPORARY_ENTITLEMENT_GRANT");
    static final String EXPIRATION = "EXPIRATION";

    private final AppFamilyRepository families;
    private final SubscriptionEventRepository events;
    private final ObjectMapper json;
    private final byte[] secret;

    public RevenueCatWebhookService(AppFamilyRepository families, SubscriptionEventRepository events,
                                    ObjectMapper json,
                                    @Value("${app.family.premium.revenuecat-webhook-secret:}") String secret) {
        this.families = families;
        this.events = events;
        this.json = json;
        this.secret = secret == null || secret.isBlank() ? null : secret.trim().getBytes(StandardCharsets.UTF_8);
    }

    /** 404 while no secret is configured (webhook off), 401 unless {@code Bearer <secret>} matches. */
    public void authorize(String authorization) {
        if (secret == null) {
            throw ApiException.notFound("Nenalezeno");
        }
        String provided = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : "";
        if (!MessageDigest.isEqual(secret, provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Neplatný klíč");
        }
    }

    @Transactional
    public void handle(String body) {
        JsonNode event = parse(body).path("event");
        String eventId = text(event, "id");
        String type = text(event, "type");
        if (eventId == null || type == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí event.id nebo event.type");
        }
        // The row lock also serialises two deliveries of one event; the unique event_id is the backstop.
        Optional<AppFamily> family = resolveFamily(event).flatMap(families::lockById);
        if (events.existsByEventId(eventId)) {
            log.info("RevenueCat event {} already processed", eventId);
            return;
        }
        Instant expiresAt = event.path("expiration_at_ms").canConvertToLong()
                ? Instant.ofEpochMilli(event.path("expiration_at_ms").asLong()) : null;

        SubscriptionEvent e = new SubscriptionEvent();
        e.setEventId(eventId);
        e.setFamilyId(family.map(AppFamily::getId).orElse(null));
        e.setType(cut(type, 64));
        e.setProductId(cut(text(event, "product_id"), 255));
        e.setStore(cut(text(event, "store"), 64));
        e.setEnvironment(cut(text(event, "environment"), 32));
        e.setExpiresAt(expiresAt);
        e.setReceivedAt(Instant.now());
        e.setPayload(body);
        events.saveAndFlush(e);

        if (family.isEmpty()) {
            log.warn("RevenueCat event {} ({}) for unknown family, stored without one", eventId, type);
            return;
        }
        AppFamily f = family.get();
        if (GRANTS.contains(type) || EXPIRATION.equals(type)) {
            if (expiresAt == null) {
                // Lifetime / consumable purchases have no expiration; nothing is sold that way yet.
                log.warn("RevenueCat event {} ({}) without expiration, family {} unchanged", eventId, type, f.getId());
                return;
            }
            f.setPremiumStoreUntil(expiresAt);
            families.save(f);
            log.info("RevenueCat {} for family {}: store access until {}", type, f.getId(), expiresAt);
        } else {
            // CANCELLATION keeps access until the expiration; BILLING_ISSUE, TRANSFER, TEST etc. are only stored.
            log.info("RevenueCat {} for family {} stored, no change", type, f.getId());
        }
    }

    /** {@code app_user_id}, then {@code original_app_user_id}, then {@code aliases}: the first existing family. */
    private Optional<String> resolveFamily(JsonNode event) {
        List<String> candidates = new ArrayList<>();
        candidates.add(text(event, "app_user_id"));
        candidates.add(text(event, "original_app_user_id"));
        event.path("aliases").forEach(a -> candidates.add(a.isTextual() ? a.asText() : null));
        return candidates.stream()
                // Family ids are UUIDs; skips RevenueCat's "$RCAnonymousID:…" ids without a query.
                .filter(id -> id != null && id.length() == 36 && !id.startsWith("$"))
                .distinct()
                .filter(families::existsById)
                .findFirst();
    }

    private JsonNode parse(String body) {
        try {
            return json.readTree(body == null ? "" : body);
        } catch (JsonProcessingException ex) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Neplatná data");
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isTextual() && !v.asText().isBlank() ? v.asText() : null;
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
