package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppChild;
import cz.hopik4kids.cms.familyapp.domain.AppCrew;
import cz.hopik4kids.cms.familyapp.domain.School;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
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
 * Leaderboard (docs/family-app.md §4.9), points = challenge points earned in the current Prague calendar month.
 * <ul>
 * <li>{@code crew} ({@code crewId} = one of my crews): every member family with its own points. No privacy
 * threshold: members chose to share with each other.</li>
 * <li>{@code school}: kindergartens and primary schools in the city of my first child with a school. Score =
 * points averaged over the school's <b>active</b> families, rounded, so big schools don't win by size alone.
 * A family counts once in every distinct school its children attend. A school with fewer active families
 * than {@code app.family.leaderboard-min-families} (default 3) is hidden, so one family's points can't be
 * read off. Families are never listed.</li>
 * </ul>
 * Equal scores share a rank (1, 1, 3).
 */
@Service
public class LeaderboardService {

    private final FamilyActivityQueries queries;
    private final AppChildRepository children;
    private final SchoolRepository schools;
    private final CrewService crewService;
    private final int minFamilies;

    public LeaderboardService(FamilyActivityQueries queries, AppChildRepository children, SchoolRepository schools,
                              CrewService crewService,
                              @Value("${app.family.leaderboard-min-families:3}") int minFamilies) {
        this.queries = queries;
        this.children = children;
        this.schools = schools;
        this.crewService = crewService;
        this.minFamilies = Math.max(1, minFamilies);
    }

    @Transactional(readOnly = true)
    public LeaderboardDto leaderboard(String familyId, String scope, String crewId, Instant now) {
        if ("crew".equals(scope)) {
            return crew(familyId, crewId, now);
        }
        if ("school".equals(scope)) {
            return school(familyId, now);
        }
        throw ApiException.badRequest("INVALID_SCOPE", "scope musí být crew nebo school");
    }

    /** 404 when {@code crewId} is missing or the family isn't a member. */
    private LeaderboardDto crew(String familyId, String crewId, Instant now) {
        AppCrew crew = crewService.memberCrew(familyId, crewId);
        List<Group> groups = crewService.memberInfos(crew, now).stream().map(m -> {
            Group g = new Group(m.familyId(), m.nicknames(), null, m.familyId().equals(familyId));
            g.families.add(m.familyId());
            g.points = m.points();
            return g;
        }).toList();
        return new LeaderboardDto("crew", crew.getName(), ranked(groups, g -> g.points));
    }

    private LeaderboardDto school(String familyId, Instant now) {
        List<AppChild> mine = children.findByFamilyIdOrderByCreatedAtAsc(familyId);
        School home = mine.stream().map(AppChild::getSchoolId).filter(Objects::nonNull).findFirst()
                .flatMap(schools::findById).orElse(null);
        if (home == null) {
            return new LeaderboardDto("school", null, List.of());
        }
        Set<String> mySchools = new HashSet<>();
        mine.forEach(c -> mySchools.add(c.getSchoolId()));

        LocalDate from = FamilyTime.today(now).withDayOfMonth(1);
        LocalDate to = from.plusMonths(1);
        Set<String> active = queries.activeFamilies(from, to);
        Map<String, Long> points = queries.challengePoints(from, to);
        Map<String, Group> groups = new LinkedHashMap<>();
        for (SchoolMembership m : queries.schoolMemberships(home.getCityKey())) {
            if (!active.contains(m.familyId())) {
                continue;
            }
            Group g = groups.computeIfAbsent(m.schoolId(),
                    k -> new Group(m.schoolId(), m.schoolName(), m.street(), mySchools.contains(m.schoolId())));
            if (g.families.add(m.familyId())) {
                g.points += points.getOrDefault(m.familyId(), 0L);
            }
        }
        List<Group> visible = groups.values().stream().filter(g -> g.families.size() >= minFamilies).toList();
        return new LeaderboardDto("school", home.getCity(), ranked(visible, Group::average));
    }

    /** Highest score first; ties share a rank, then more families, then name. */
    private static List<LeaderboardEntryDto> ranked(List<Group> groups, ToLongFunction<Group> score) {
        List<Group> sorted = new ArrayList<>(groups);
        sorted.sort(Comparator.comparingLong(score).reversed()
                .thenComparing(Comparator.comparingInt((Group g) -> g.families.size()).reversed())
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
            out.add(new LeaderboardEntryDto(rank, g.id, g.name, g.subtitle, s, g.families.size(), g.mine));
        }
        return out;
    }

    private static final class Group {
        final String id;
        final String name;
        final String subtitle;
        final boolean mine;
        final Set<String> families = new HashSet<>();
        long points;

        Group(String id, String name, String subtitle, boolean mine) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.mine = mine;
        }

        long average() {
            return families.isEmpty() ? 0 : Math.round((double) points / families.size());
        }
    }
}
