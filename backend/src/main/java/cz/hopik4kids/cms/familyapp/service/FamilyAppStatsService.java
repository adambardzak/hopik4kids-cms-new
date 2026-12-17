package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.ReportStatus;
import cz.hopik4kids.cms.familyapp.repository.AppCrewMemberRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.ContentReportRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import cz.hopik4kids.cms.familyapp.repository.AppCrewRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.web.dto.FamilyAppStatsDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Admin overview numbers for the family app. */
@Service
public class FamilyAppStatsService {

    private final FamilyActivityQueries queries;
    private final AppFamilyRepository families;
    private final RedemptionRepository redemptions;
    private final FamilyPremium premium;
    private final AppCrewRepository crews;
    private final AppCrewMemberRepository crewMembers;
    private final AppProfileRepository profiles;
    private final WorkoutRepository workouts;
    private final ContentReportRepository reports;

    public FamilyAppStatsService(FamilyActivityQueries queries, AppFamilyRepository families,
                                 RedemptionRepository redemptions, FamilyPremium premium, AppCrewRepository crews,
                                 AppCrewMemberRepository crewMembers, AppProfileRepository profiles,
                                 WorkoutRepository workouts, ContentReportRepository reports) {
        this.profiles = profiles;
        this.workouts = workouts;
        this.reports = reports;
        this.queries = queries;
        this.families = families;
        this.redemptions = redemptions;
        this.premium = premium;
        this.crews = crews;
        this.crewMembers = crewMembers;
    }

    @Transactional(readOnly = true)
    public FamilyAppStatsDto stats(Instant now) {
        LocalDate today = FamilyTime.today(now);
        LocalDate week = today.with(DayOfWeek.MONDAY);
        LocalDate month = today.withDayOfMonth(1);
        Map<String, Long> activeWeek = queries.activeProfilesByKind(week, week.plusWeeks(1));
        Map<String, Long> raw = queries.redemptionsByStatus(month, month.plusMonths(1));
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (RedemptionStatus s : RedemptionStatus.values()) {
            byStatus.put(s.name().toLowerCase(Locale.ROOT), raw.getOrDefault(s.name(), 0L));
        }
        return new FamilyAppStatsDto(
                families.count(),
                queries.activeFamilies(week, week.plusWeeks(1)).size(),
                queries.activeFamilies(month, month.plusMonths(1)).size(),
                queries.completedChallenges(week, week.plusWeeks(1)),
                queries.completedChallenges(month, month.plusMonths(1)),
                queries.pointsAwarded(week, week.plusWeeks(1)),
                queries.pointsAwarded(month, month.plusMonths(1)),
                byStatus,
                redemptions.countByStatus(RedemptionStatus.PENDING_PICKUP),
                week, month,
                premium.enabled(),
                families.countByPremiumStoreUntilAfter(now),
                families.countByPremiumManualUntilAfter(now),
                crews.count(),
                crewMembers.countDistinctProfiles(),
                profiles.countByKind(ProfileKind.ADULT),
                profiles.count() - profiles.countByKind(ProfileKind.ADULT),
                activeWeek.getOrDefault(ProfileKind.ADULT.name(), 0L),
                activeWeek.entrySet().stream().filter(e -> !e.getKey().equals(ProfileKind.ADULT.name()))
                        .mapToLong(Map.Entry::getValue).sum(),
                workouts.countByDeletedAtIsNullAndStartedAtGreaterThanEqualAndStartedAtLessThan(
                        FamilyTime.startOf(week), FamilyTime.startOf(week.plusWeeks(1))),
                reports.countByStatus(ReportStatus.OPEN));
    }
}
