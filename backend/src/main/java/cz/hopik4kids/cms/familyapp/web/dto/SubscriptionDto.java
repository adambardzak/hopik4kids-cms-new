package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.Instant;

/**
 * Mobile {@code Family.subscription} (docs/family-app.md §10). {@code required} = paywall switched on,
 * {@code active} = the family has full access, {@code until} = the later of the store and manual dates
 * (may be in the past), {@code source} = {@code store|manual} of the active grant, {@code null} when none.
 */
public record SubscriptionDto(boolean active, boolean required, Instant until, String source) {
}
