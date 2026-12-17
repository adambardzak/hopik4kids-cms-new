package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.web.dto.SubscriptionDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Subscription access rule (docs/family-app.md §10): a family has full access when the paywall is off
 * ({@code app.family.premium.enabled=false}, the default), or it paid in the store, or the admin granted
 * free access, until a time after now. Nothing is gated on it yet; the app only reads it from {@code /me}.
 */
@Component
public class FamilyPremium {

    public static final String SOURCE_STORE = "store";
    public static final String SOURCE_MANUAL = "manual";

    private final boolean enabled;

    public FamilyPremium(@Value("${app.family.premium.enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public SubscriptionDto status(AppFamily f, Instant now) {
        Instant store = f.getPremiumStoreUntil();
        Instant manual = f.getPremiumManualUntil();
        boolean storeActive = store != null && store.isAfter(now);
        boolean manualActive = manual != null && manual.isAfter(now);
        Instant until = later(store, manual);
        String source = null;
        if (storeActive || manualActive) {
            // The grant that lasts longer; the store wins a tie (it renews on its own).
            source = storeActive && (!manualActive || !manual.isAfter(store)) ? SOURCE_STORE : SOURCE_MANUAL;
        }
        return new SubscriptionDto(!enabled || storeActive || manualActive, enabled, until, source);
    }

    private static Instant later(Instant a, Instant b) {
        if (a == null) {
            return b;
        }
        return b == null || a.isAfter(b) ? a : b;
    }
}
