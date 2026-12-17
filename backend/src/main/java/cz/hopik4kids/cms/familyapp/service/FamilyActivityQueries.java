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
 * Aggregate queries for the leaderboard and the admin overview. A <b>household</b> is active in a period when
 * it has a daily activity row, a completed challenge or a workout in it (docs/family-app.md §4.9); a
 * <b>profile</b> is active when it completed a challenge or took part in a workout (docs/app-v2.md).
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
                select pr.family_id from challenge_progress cp join app_profile pr on pr.id = cp.profile_id
                 where cp.status = 'COMPLETED' and cp.completed_at >= :fromTs and cp.completed_at < :toTs
                union
                select family_id from workout
                 where deleted_at is null and started_at >= :fromTs and started_at < :toTs
                """, period(from, to), String.class));
    }

    public Set<String> activeProfiles(LocalDate from, LocalDate to) {
        return new HashSet<>(jdbc.queryForList("""
                select profile_id from challenge_progress
                 where status = 'COMPLETED' and completed_at >= :fromTs and completed_at < :toTs
                union
                select wp.profile_id from workout_participant wp join workout w on w.id = wp.workout_id
                 where w.deleted_at is null and w.started_at >= :fromTs and w.started_at < :toTs
                """, period(from, to), String.class));
    }

    /** Active profiles in the period by kind (enum name). */
    public Map<String, Long> activeProfilesByKind(LocalDate from, LocalDate to) {
        Map<String, Long> out = new HashMap<>();
        jdbc.query("""
                select p.kind, count(*) as n from app_profile p where p.id in (
                  select profile_id from challenge_progress
                   where status = 'COMPLETED' and completed_at >= :fromTs and completed_at < :toTs
                  union
                  select wp.profile_id from workout_participant wp join workout w on w.id = wp.workout_id
                   where w.deleted_at is null and w.started_at >= :fromTs and w.started_at < :toTs)
                 group by p.kind
                """, period(from, to), rs -> {
            out.put(rs.getString("kind"), rs.getLong("n"));
        });
        return out;
    }

    /** Challenge points (after the daily cap) per profile in the period. */
    public Map<String, Long> challengePoints(LocalDate from, LocalDate to) {
        Map<String, Long> out = new HashMap<>();
        jdbc.query("""
                select profile_id, sum(delta) as pts from points_ledger
                 where reason = 'CHALLENGE_COMPLETED' and created_at >= :fromTs and created_at < :toTs
                 group by profile_id
                """, period(from, to), rs -> {
            out.put(rs.getString("profile_id"), rs.getLong("pts"));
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

    /** Challenge points in the period for the given profiles only (crew); profiles without points are absent. */
    public Map<String, Long> challengePoints(LocalDate from, LocalDate to, Collection<String> profileIds) {
        Map<String, Long> out = new HashMap<>();
        if (profileIds.isEmpty()) {
            return out;
        }
        jdbc.query("""
                select profile_id, sum(delta) as pts from points_ledger
                 where reason = 'CHALLENGE_COMPLETED' and created_at >= :fromTs and created_at < :toTs
                   and profile_id in (:ids)
                 group by profile_id
                """, period(from, to).addValue("ids", profileIds), rs -> {
            out.put(rs.getString("profile_id"), rs.getLong("pts"));
        });
        return out;
    }

    /**
     * XP earned in the period by the given profiles: workout XP of workouts started in it (not deleted) plus
     * {@link XpService#PER_CHALLENGE} per challenge completed in it.
     */
    public Map<String, Long> xp(LocalDate from, LocalDate to, Collection<String> profileIds) {
        Map<String, Long> out = new HashMap<>();
        if (profileIds.isEmpty()) {
            return out;
        }
        jdbc.query("""
                select profile_id, sum(xp) as xp from (
                  select wp.profile_id, wp.xp_awarded as xp from workout_participant wp
                    join workout w on w.id = wp.workout_id
                   where w.deleted_at is null and w.started_at >= :fromTs and w.started_at < :toTs
                     and wp.profile_id in (:ids)
                  union all
                  select profile_id, :perChallenge as xp from challenge_progress
                   where status = 'COMPLETED' and completed_at >= :fromTs and completed_at < :toTs
                     and profile_id in (:ids)
                ) x group by profile_id
                """, period(from, to).addValue("ids", profileIds).addValue("perChallenge", XpService.PER_CHALLENGE), rs -> {
            out.put(rs.getString("profile_id"), rs.getLong("xp"));
        });
        return out;
    }

    /** One row per child profile with a school in the city (inactive schools included). */
    public record SchoolMembership(String profileId, String familyId, String schoolId, String schoolName, String street) {
    }

    public List<SchoolMembership> schoolMemberships(String cityKey) {
        return jdbc.query("""
                select p.id as profile_id, p.family_id, s.id as school_id, s.name, s.street
                  from app_profile p
                  join school s on s.id = p.school_id
                 where s.city_key = :cityKey and p.kind <> 'ADULT'
                """, new MapSqlParameterSource("cityKey", cityKey), (rs, i) -> new SchoolMembership(
                rs.getString("profile_id"), rs.getString("family_id"), rs.getString("school_id"),
                rs.getString("name"), rs.getString("street")));
    }

    private static MapSqlParameterSource period(LocalDate from, LocalDate to) {
        return new MapSqlParameterSource()
                .addValue("fromDate", Date.valueOf(from))
                .addValue("toDate", Date.valueOf(to))
                .addValue("fromTs", Timestamp.from(FamilyTime.startOf(from)))
                .addValue("toTs", Timestamp.from(FamilyTime.startOf(to)));
    }
}
