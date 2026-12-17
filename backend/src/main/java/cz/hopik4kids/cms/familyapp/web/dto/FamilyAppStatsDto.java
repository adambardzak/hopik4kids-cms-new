package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.LocalDate;
import java.util.Map;

/**
 * Admin "Přehled" (docs/family-app.md §6). Week = Monday to Sunday, month = calendar month, both Prague.
 * Active family = daily activity or a completed challenge in the period. Points = challenge points paid.
 * Subscriptions (§10): families paid in the store / with free access from the admin, right now.
 * Crews (§4.11): crews and families in at least one, right now.
 */
public record FamilyAppStatsDto(long familiesTotal, long activeFamiliesWeek, long activeFamiliesMonth,
                                long challengesCompletedWeek, long challengesCompletedMonth,
                                long pointsAwardedWeek, long pointsAwardedMonth,
                                Map<String, Long> redemptionsMonth, long pendingPickups,
                                LocalDate weekStart, LocalDate monthStart,
                                boolean subscriptionsRequired, long storeSubscriptionsActive,
                                long manualGrantsActive, long crewsTotal, long familiesInCrews) {
}
