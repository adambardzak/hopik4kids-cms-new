package cz.hopik4kids.cms.familyapp;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The v1 → v2 data migration (V39, docs/app-v2.md §2) on a seeded v1 database: Flyway brings a fresh schema to
 * V38, the test writes v1 rows, then V39+ runs. Same Postgres container, own schema, no Spring context.
 */
class ProfileMigrationTest {

    private static final String SCHEMA = "v1_to_v2";

    private final DriverManagerDataSource ds = dataSource();
    private final JdbcTemplate jdbc = new JdbcTemplate(ds);

    private static DriverManagerDataSource dataSource() {
        String url = FamilyAppTestBase.POSTGRES.getJdbcUrl();
        DriverManagerDataSource ds = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?")
                + "currentSchema=" + SCHEMA, FamilyAppTestBase.POSTGRES.getUsername(),
                FamilyAppTestBase.POSTGRES.getPassword());
        return ds;
    }

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(ds).schemas(SCHEMA).locations("classpath:db/migration")
                .target(target).cleanDisabled(false).load();
    }

    @AfterEach
    void dropSchema() {
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    }

    private void insert(String sql, Object... args) {
        jdbc.update(sql, args);
    }

    @Test
    void v1FamiliesBecomeHouseholdsWithProfiles() {
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
        flyway("38").migrate();

        String ts = "now() - interval '%d minutes'";
        insert("insert into school (id, created_at, updated_at, kind, izo, red_izo, name, street, city, district, city_key,"
                + " search_text) values ('ms1', now(), now(), 'KINDERGARTEN', '1', '1', 'MŠ', null, 'Plzeň', 'Plzeň-město',"
                + " 'CZ0323-plzen', 'ms'), ('zs1', now(), now(), 'PRIMARY', '2', '2', 'ZŠ', null, 'Plzeň', 'Plzeň-město',"
                + " 'CZ0323-plzen', 'zs')");
        for (String f : List.of("f1", "f2", "f3")) {
            insert("insert into app_family (id, created_at, updated_at, public_nickname) values (?, now(), now(), ?)",
                    f, f.equals("f2") ? "Běžci" : null);
        }
        insert("insert into app_parent (id, created_at, updated_at, family_id, email) values"
                + " ('p1', " + ts.formatted(60) + ", now(), 'f1', 'p1@x.cz'),"
                + " ('p1b', " + ts.formatted(30) + ", now(), 'f1', 'p1b@x.cz'),"
                + " ('p2', now(), now(), 'f2', 'p2@x.cz'), ('p3', now(), now(), 'f3', 'p3@x.cz')");
        // f1: older child at a kindergarten, younger at a primary school, a third without school.
        insert("insert into app_child (id, created_at, updated_at, family_id, nickname, avatar, school_id) values"
                + " ('c1', " + ts.formatted(50) + ", now(), 'f1', 'Kuba', 'fox', 'ms1'),"
                + " ('c2', " + ts.formatted(40) + ", now(), 'f1', 'Ema', 'owl', 'zs1'),"
                + " ('c3', " + ts.formatted(20) + ", now(), 'f1', 'Ája', 'cat', null)");
        insert("insert into challenge (id, created_at, updated_at, type, title, goal_kind, target, starts_on, ends_on,"
                + " sync_grace_until, points, status) values ('ch1', now(), now(), 'STEPS', 'Kroky', 'TOTAL', 1000,"
                + " current_date, current_date, now() + interval '1 day', 30, 'PUBLISHED')");
        insert("insert into points_ledger (id, created_at, updated_at, family_id, delta, reason, challenge_id) values"
                + " ('l1', now(), now(), 'f1', 30, 'CHALLENGE_COMPLETED', 'ch1'),"
                + " ('l2', now(), now(), 'f1', 100, 'ADMIN_ADJUSTMENT', null),"
                + " ('l3', now(), now(), 'f2', 30, 'CHALLENGE_COMPLETED', 'ch1')");
        insert("insert into challenge_progress (id, created_at, updated_at, challenge_id, family_id, source, current,"
                + " target, status) values ('pr1', now(), now(), 'ch1', 'f1', 'HEALTHKIT', 1200, 1000, 'COMPLETED')");
        insert("insert into reward (id, created_at, updated_at, type, title, price_points) values"
                + " ('r1', now(), now(), 'PHYSICAL', 'Ponožky', 10)");
        insert("insert into redemption (id, created_at, updated_at, reward_id, family_id, status, points_spent) values"
                + " ('red1', now(), now(), 'r1', 'f1', 'HANDED_OVER', 10), ('red0', now(), now(), 'r1', null, 'EXPIRED', 10)");
        insert("insert into points_ledger (id, created_at, updated_at, family_id, delta, reason, redemption_id) values"
                + " ('l4', now(), now(), 'f1', -10, 'REDEMPTION', 'red1')");
        insert("insert into app_crew (id, created_at, updated_at, name, invite_code, owner_family_id) values"
                + " ('crew1', now(), now(), 'Rychlí ježci', 'ABCDEF', 'f1')");
        insert("insert into app_crew_member (id, created_at, updated_at, crew_id, family_id) values"
                + " ('m1', " + ts.formatted(10) + ", now(), 'crew1', 'f1'), ('m2', now(), now(), 'crew1', 'f2')");
        insert("insert into daily_activity (id, created_at, updated_at, family_id, date, steps, distance_meters, source)"
                + " values ('d1', now(), now(), 'f1', current_date, 5000, 3000, 'HEALTHKIT')");

        flyway("latest").migrate();

        // Children keep their ids; kind follows the school, no school = kindergarten.
        Map<String, Object> c1 = jdbc.queryForMap("select * from app_profile where id = 'c1'");
        assertThat(c1).containsEntry("kind", "KINDERGARTEN").containsEntry("family_id", "f1")
                .containsEntry("nickname", "Kuba").containsEntry("school_id", "ms1").containsEntry("xp", 0)
                .containsEntry("level", 1);
        assertThat(c1.get("parent_id")).isNull();
        assertThat(jdbc.queryForObject("select kind from app_profile where id = 'c2'", String.class)).isEqualTo("SCHOOL");
        assertThat(jdbc.queryForObject("select kind from app_profile where id = 'c3'", String.class)).isEqualTo("KINDERGARTEN");
        // No adult profiles for families with children; a childless family with data gets one for its parent.
        assertThat(jdbc.queryForObject("select count(*) from app_profile where family_id = 'f1'", Integer.class)).isEqualTo(3);
        Map<String, Object> f2 = jdbc.queryForMap("select * from app_profile where family_id = 'f2'");
        assertThat(f2).containsEntry("kind", "ADULT").containsEntry("parent_id", "p2").containsEntry("nickname", "Běžci");
        assertThat(jdbc.queryForObject("select count(*) from app_profile where family_id = 'f3'", Integer.class)).isZero();

        // History of f1 → its oldest child.
        assertThat(jdbc.queryForList("select profile_id from points_ledger where id in ('l1', 'l2', 'l4')", String.class))
                .containsOnly("c1");
        assertThat(jdbc.queryForObject("select profile_id from points_ledger where id = 'l3'", String.class))
                .isEqualTo(f2.get("id"));
        assertThat(jdbc.queryForObject("select profile_id from challenge_progress where id = 'pr1'", String.class))
                .isEqualTo("c1");
        Map<String, Object> red = jdbc.queryForMap("select family_id, profile_id from redemption where id = 'red1'");
        assertThat(red).containsEntry("family_id", "f1").containsEntry("profile_id", "c1");
        assertThat(jdbc.queryForObject("select profile_id from redemption where id = 'red0'", String.class)).isNull();
        // Crews: members and owner are profiles now.
        assertThat(jdbc.queryForObject("select owner_profile_id from app_crew where id = 'crew1'", String.class))
                .isEqualTo("c1");
        assertThat(jdbc.queryForList("select profile_id from app_crew_member where crew_id = 'crew1' order by created_at",
                String.class)).containsExactly("c1", (String) f2.get("id"));
        // Daily totals belong to the household's first parent's phone.
        assertThat(jdbc.queryForObject("select parent_id from daily_activity where id = 'd1'", String.class)).isEqualTo("p1");
        // v1 challenges are for everyone; the wardrobe is seeded; app_child is gone.
        assertThat(jdbc.queryForObject("select audiences from challenge where id = 'ch1'", String.class))
                .isEqualTo("ADULT,KINDERGARTEN,SCHOOL");
        assertThat(jdbc.queryForObject("select count(*) from wardrobe_item", Integer.class)).isEqualTo(11);
        assertThat(jdbc.queryForObject("select unlock_level from wardrobe_item where key = 'crown'", Integer.class))
                .isEqualTo(15);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables where table_schema = ?"
                + " and table_name = 'app_child'", Integer.class, SCHEMA)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from information_schema.columns where table_schema = ?"
                + " and table_name = 'points_ledger' and column_name = 'family_id'", Integer.class, SCHEMA)).isZero();
        // A challenge still pays out once per profile.
        jdbc.update("insert into points_ledger (id, created_at, updated_at, profile_id, delta, reason, challenge_id)"
                + " values ('l5', now(), now(), 'c2', 30, 'CHALLENGE_COMPLETED', 'ch1')");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("insert into points_ledger"
                + " (id, created_at, updated_at, profile_id, delta, reason, challenge_id)"
                + " values ('l6', now(), now(), 'c2', 30, 'CHALLENGE_COMPLETED', 'ch1')"))
                .hasMessageContaining("uq_points_ledger_challenge");
    }
}
