package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.service.FamilyActivityQueries.Membership;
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
import java.util.Set;

/**
 * Leaderboard (docs/family-app.md §4.9). Score of a class or kindergarten = challenge points earned in
 * the current Prague calendar month, averaged over its <b>active</b> families, rounded to a whole number,
 * so big kindergartens don't win by size alone. A family counts once in every distinct class (and
 * kindergarten) its children are in. Privacy: a class or kindergarten with fewer active families than
 * {@code app.family.leaderboard-min-families} (default 3) is not shown, so one family's points can't be
 * read off; its families still count for their kindergarten. Equal scores share a rank (1, 1, 3).
 * Families are never listed.
 */
@Service
public class LeaderboardService {

    private final FamilyActivityQueries queries;
    private final int minFamilies;

    public LeaderboardService(FamilyActivityQueries queries,
                              @Value("${app.family.leaderboard-min-families:3}") int minFamilies) {
        this.queries = queries;
        this.minFamilies = Math.max(1, minFamilies);
    }

    @Transactional(readOnly = true)
    public List<LeaderboardEntryDto> leaderboard(String scope, Instant now) {
        boolean classes;
        if ("class".equals(scope)) {
            classes = true;
        } else if ("kindergarten".equals(scope)) {
            classes = false;
        } else {
            throw ApiException.badRequest("INVALID_SCOPE", "scope musí být class nebo kindergarten");
        }
        LocalDate today = FamilyTime.today(now);
        LocalDate from = today.withDayOfMonth(1);
        LocalDate to = from.plusMonths(1);
        Set<String> active = queries.activeFamilies(from, to);
        Map<String, Long> points = queries.challengePoints(from, to);

        Map<String, Group> groups = new LinkedHashMap<>();
        for (Membership m : queries.memberships()) {
            if (!active.contains(m.familyId()) || (classes && !m.classActive())) {
                continue;
            }
            Group g = classes
                    ? groups.computeIfAbsent(m.classId(), k -> new Group(m.classId(), m.className(), m.kindergartenName()))
                    : groups.computeIfAbsent(m.kindergartenId(), k -> new Group(m.kindergartenId(), m.kindergartenName(), null));
            if (g.families.add(m.familyId())) {
                g.points += points.getOrDefault(m.familyId(), 0L);
            }
        }

        List<Group> sorted = new ArrayList<>(groups.values().stream()
                .filter(g -> g.families.size() >= minFamilies).toList());
        sorted.sort(Comparator.comparingLong(Group::score).reversed()
                .thenComparing(Comparator.comparingInt((Group g) -> g.families.size()).reversed())
                .thenComparing(g -> g.name == null ? "" : g.name));
        List<LeaderboardEntryDto> out = new ArrayList<>();
        int rank = 0;
        long previous = Long.MIN_VALUE;
        for (int i = 0; i < sorted.size(); i++) {
            Group g = sorted.get(i);
            if (g.score() != previous) {
                rank = i + 1;
                previous = g.score();
            }
            out.add(new LeaderboardEntryDto(rank, classes ? "class" : "kindergarten", g.id, g.name,
                    g.kindergartenName, g.score(), g.families.size()));
        }
        return out;
    }

    private static final class Group {
        final String id;
        final String name;
        final String kindergartenName;
        final Set<String> families = new HashSet<>();
        long points;

        Group(String id, String name, String kindergartenName) {
            this.id = id;
            this.name = name;
            this.kindergartenName = kindergartenName;
        }

        long score() {
            return families.isEmpty() ? 0 : Math.round((double) points / families.size());
        }
    }
}
