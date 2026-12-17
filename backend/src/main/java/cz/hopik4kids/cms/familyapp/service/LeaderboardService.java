package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppCrew;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.School;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.FamilyActivityQueries.SchoolMembership;
import cz.hopik4kids.cms.familyapp.web.dto.LeaderboardDto;
import cz.hopik4kids.cms.familyapp.web.dto.LeaderboardEntryDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToLongFunction;

/**
 * Leaderboard (docs/family-app.md §4.9, docs/app-v2.md §4), for the current Prague calendar month.
 * <ul>
 * <li>{@code crew} ({@code crewId} = a crew some profile of my household is in): one row per member profile with
 * its challenge points ({@code metric=points}, default) or XP ({@code metric=xp}). No privacy threshold: members
 * chose to share with each other.</li>
 * <li>{@code school}: kindergartens and primary schools in the city of the profile's school ({@code profileId}),
 * or without it (v1) of the household's first child with a school. Score = challenge points averaged over the
 * school's <b>active</b> child profiles (completed a challenge or took part in a workout this month), rounded.
 * A school with fewer active profiles than {@code app.family.leaderboard-min-families} (default 3) is hidden, so
 * one child's points can't be read off; {@code activeFamilies} is that count. Profiles are never listed.</li>
 * </ul>
 * Equal scores share a rank (1, 1, 3).
 */
@Service
public class LeaderboardService {

    private final FamilyActivityQueries queries;
    private final AppProfileRepository profiles;
    private final SchoolRepository schools;
    private final CrewService crewService;
    private final Profiles profileLookup;
    private final int minActive;

    public LeaderboardService(FamilyActivityQueries queries, AppProfileRepository profiles, SchoolRepository schools,
                              CrewService crewService, Profiles profileLookup,
                              @Value("${app.family.leaderboard-min-families:3}") int minActive) {
        this.queries = queries;
        this.profiles = profiles;
        this.schools = schools;
        this.crewService = crewService;
        this.profileLookup = profileLookup;
        this.minActive = Math.max(1, minActive);
    }

    @Transactional(readOnly = true)
    public LeaderboardDto leaderboard(FamilyPrincipal p, String scope, String crewId, String metric, String profileId,
                                      Instant now) {
        if ("crew".equals(scope)) {
            return crew(p.familyId(), crewId, metric, now);
        }
        if ("school".equals(scope)) {
            return school(p, profileId, now);
        }
        throw ApiException.badRequest("INVALID_SCOPE", "scope musí být crew nebo school");
    }

    /** 404 when {@code crewId} is missing or no profile of the household is a member. */
    private LeaderboardDto crew(String familyId, String crewId, String metric, Instant now) {
        boolean xp = "xp".equals(metric);
        if (metric != null && !xp && !"points".equals(metric)) {
            throw ApiException.badRequest("INVALID_METRIC", "metric musí být points nebo xp");
        }
        AppCrew crew = crewService.memberCrew(familyId, crewId);
        List<Group> groups = crewService.memberInfos(crew, now).stream().map(m -> {
            Group g = new Group(m.profileId(), m.nickname(), null, m.familyId().equals(familyId));
            g.members.add(m.profileId());
            g.points = xp ? m.xpThisMonth() : m.points();
            return g;
        }).toList();
        return new LeaderboardDto("crew", crew.getName(), ranked(groups, g -> g.points));
    }

    private LeaderboardDto school(FamilyPrincipal p, String profileId, Instant now) {
        School home;
        Set<String> mySchools = new HashSet<>();
        if (profileId != null && !profileId.isBlank()) {
            AppProfile profile = profileLookup.own(p.familyId(), profileId.trim());
            home = profile.getKind() == ProfileKind.ADULT || profile.getSchoolId() == null ? null
                    : schools.findById(profile.getSchoolId()).orElse(null);
            if (home != null) {
                mySchools.add(home.getId());
            }
        } else {
            List<AppProfile> children = profiles.findByFamilyIdOrderByCreatedAtAscIdAsc(p.familyId()).stream()
                    .filter(x -> x.getKind() != ProfileKind.ADULT).toList();
            home = children.stream().map(AppProfile::getSchoolId).filter(Objects::nonNull).findFirst()
                    .flatMap(schools::findById).orElse(null);
            children.forEach(c -> mySchools.add(c.getSchoolId()));
        }
        if (home == null) {
            return new LeaderboardDto("school", null, List.of());
        }
        LocalDate from = FamilyTime.today(now).withDayOfMonth(1);
        LocalDate to = from.plusMonths(1);
        Set<String> active = queries.activeProfiles(from, to);
        Map<String, Long> points = queries.challengePoints(from, to);
        Map<String, Group> groups = new LinkedHashMap<>();
        for (SchoolMembership m : queries.schoolMemberships(home.getCityKey())) {
            if (!active.contains(m.profileId())) {
                continue;
            }
            Group g = groups.computeIfAbsent(m.schoolId(),
                    k -> new Group(m.schoolId(), m.schoolName(), m.street(), mySchools.contains(m.schoolId())));
            if (g.members.add(m.profileId())) {
                g.points += points.getOrDefault(m.profileId(), 0L);
            }
        }
        List<Group> visible = groups.values().stream().filter(g -> g.members.size() >= minActive).toList();
        return new LeaderboardDto("school", home.getCity(), ranked(visible, Group::average));
    }

    /** Highest score first; ties share a rank, then more members, then name. */
    private static List<LeaderboardEntryDto> ranked(List<Group> groups, ToLongFunction<Group> score) {
        List<Group> sorted = new ArrayList<>(groups);
        sorted.sort(Comparator.comparingLong(score).reversed()
                .thenComparing(Comparator.comparingInt((Group g) -> g.members.size()).reversed())
                .thenComparing(g -> g.name == null ? "" : g.name));
        List<LeaderboardEntryDto> out = new ArrayList<>();
        int rank = 0;
        long previous = Long.MIN_VALUE;
        for (int i = 0; i < sorted.size(); i++) {
            Group g = sorted.get(i);
            long s = score.applyAsLong(g);
            if (s != previous) {
                rank = i + 1;
                previous = s;
            }
            out.add(new LeaderboardEntryDto(rank, g.id, g.name, g.subtitle, s, g.members.size(), g.mine));
        }
        return out;
    }

    private static final class Group {
        final String id;
        final String name;
        final String subtitle;
        final boolean mine;
        final Set<String> members = new HashSet<>();
        long points;

        Group(String id, String name, String subtitle, boolean mine) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.mine = mine;
        }

        long average() {
            return members.isEmpty() ? 0 : Math.round((double) points / members.size());
        }
    }
}
