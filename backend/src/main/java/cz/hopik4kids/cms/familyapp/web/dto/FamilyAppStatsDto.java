package cz.hopik4kids.cms.familyapp.web.dto;

import java.time.LocalDate;
import java.util.Map;

/**
 * Admin "Přehled" (docs/family-app.md §6). Week = Monday to Sunday, month = calendar month, both Prague.
 * Active family = daily activity or a completed challenge in the period. Points = challenge points paid.
 * Subscriptions (§10): families paid in the store / with free access from the admin, right now.
 * Crews (§4.11): crews and profiles in at least one, right now. v2 (docs/app-v2.md §5): profiles, active
 * profiles this week (completed a challenge or took part in a workout) by adults/children, workouts started
 * this week, reports waiting in the queue.
 */
public record FamilyAppStatsDto(long familiesTotal, long activeFamiliesWeek, long activeFamiliesMonth,
                                long challengesCompletedWeek, long challengesCompletedMonth,
                                long pointsAwardedWeek, long pointsAwardedMonth,
                                Map<String, Long> redemptionsMonth, long pendingPickups,
                                LocalDate weekStart, LocalDate monthStart,
                                boolean subscriptionsRequired, long storeSubscriptionsActive,
                                long manualGrantsActive, long crewsTotal, long profilesInCrews,
                                long adultProfiles, long childProfiles, long activeAdultProfilesWeek,
                                long activeChildProfilesWeek, long workoutsWeek, long openReports) {
}
