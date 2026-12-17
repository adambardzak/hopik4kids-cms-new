package cz.hopik4kids.cms.familyapp.service;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Aggregate queries for the leaderboard and the admin overview. A family is <b>active</b> in a period
 * when it has at least one daily activity row or completed a challenge in it (docs/family-app.md §4.9).
 * Periods are Prague days {@code [from, to)}.
 */
@Component
public class FamilyActivityQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public FamilyActivityQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Set<String> activeFamilies(LocalDate from, LocalDate to) {
        return new HashSet<>(jdbc.queryForList("""
                select family_id from daily_activity where date >= :fromDate and date < :toDate
                union
                select family_id from challenge_progress
                 where status = 'COMPLETED' and completed_at >= :fromTs and completed_at < :toTs
                """, period(from, to), String.class));
    }

    /** Challenge points (after the daily cap) per family in the period. */
    public Map<String, Long> challengePoints(LocalDate from, LocalDate to) {
        Map<String, Long> out = new HashMap<>();
        jdbc.query("""
                select family_id, sum(delta) as pts from points_ledger
                 where reason = 'CHALLENGE_COMPLETED' and created_at >= :fromTs and created_at < :toTs
                 group by family_id
                """, period(from, to), rs -> {
            out.put(rs.getString("family_id"), rs.getLong("pts"));
        });
        return out;
    }

    public long completedChallenges(LocalDate from, LocalDate to) {
        Long n = jdbc.queryForObject("""
                select count(*) from challenge_progress
                 where status = 'COMPLETED' and completed_at >= :fromTs and completed_at < :toTs
                """, period(from, to), Long.class);
        return n == null ? 0 : n;
    }

    public long pointsAwarded(LocalDate from, LocalDate to) {
        return challengePoints(from, to).values().stream().mapToLong(Long::longValue).sum();
    }

    /** Redemptions created in the period by status (enum name). */
    public Map<String, Long> redemptionsByStatus(LocalDate from, LocalDate to) {
        Map<String, Long> out = new HashMap<>();
        jdbc.query("""
                select status, count(*) as n from redemption
                 where created_at >= :fromTs and created_at < :toTs group by status
                """, period(from, to), rs -> {
            out.put(rs.getString("status"), rs.getLong("n"));
        });
        return out;
    }

    /** Challenge points in the period for the given families only (crew); families without points are absent. */
    public Map<String, Long> challengePoints(LocalDate from, LocalDate to, Collection<String> familyIds) {
        Map<String, Long> out = new HashMap<>();
        if (familyIds.isEmpty()) {
            return out;
        }
        jdbc.query("""
                select family_id, sum(delta) as pts from points_ledger
                 where reason = 'CHALLENGE_COMPLETED' and created_at >= :fromTs and created_at < :toTs
                   and family_id in (:ids)
                 group by family_id
                """, period(from, to).addValue("ids", familyIds), rs -> {
            out.put(rs.getString("family_id"), rs.getLong("pts"));
        });
        return out;
    }

    /** One row per (family, school) for children with a school in the city (inactive schools included). */
    public record SchoolMembership(String familyId, String schoolId, String schoolName, String street) {
    }

    public List<SchoolMembership> schoolMemberships(String cityKey) {
        return jdbc.query("""
                select distinct ch.family_id, s.id as school_id, s.name, s.street
                  from app_child ch
                  join school s on s.id = ch.school_id
                 where s.city_key = :cityKey
                """, new MapSqlParameterSource("cityKey", cityKey), (rs, i) -> new SchoolMembership(
                rs.getString("family_id"), rs.getString("school_id"), rs.getString("name"), rs.getString("street")));
    }

    private static MapSqlParameterSource period(LocalDate from, LocalDate to) {
        return new MapSqlParameterSource()
                .addValue("fromDate", Date.valueOf(from))
                .addValue("toDate", Date.valueOf(to))
                .addValue("fromTs", Timestamp.from(FamilyTime.startOf(from)))
                .addValue("toTs", Timestamp.from(FamilyTime.startOf(to)));
    }
}
