package cz.hopik4kids.cms.familyapp;

import cz.hopik4kids.cms.familyapp.service.FamilyActivityQueries;
import cz.hopik4kids.cms.familyapp.service.FamilyActivityQueries.Membership;
import cz.hopik4kids.cms.familyapp.service.LeaderboardService;
import cz.hopik4kids.cms.familyapp.web.dto.LeaderboardEntryDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Leaderboard math without a database: averages, ties, inactive families, families in two classes. */
class LeaderboardServiceTest {

    private final FamilyActivityQueries queries = mock(FamilyActivityQueries.class);
    private final LeaderboardService service = new LeaderboardService(queries, 1);

    @BeforeEach
    void setUp() {
        // kg1: A, B; kg2: C, E and the hidden class D.
        when(queries.memberships()).thenReturn(List.of(
                new Membership("f1", "A", "Berušky", true, "kg1", "MŠ Sluníčko"),
                new Membership("f2", "A", "Berušky", true, "kg1", "MŠ Sluníčko"),
                new Membership("f3", "B", "Žabičky", true, "kg1", "MŠ Sluníčko"),
                new Membership("f4", "B", "Žabičky", true, "kg1", "MŠ Sluníčko"),   // f4 has kids in B and C
                new Membership("f4", "C", "Medvídci", true, "kg2", "MŠ Pohádka"),
                new Membership("f5", "E", "Sovičky", true, "kg2", "MŠ Pohádka"),
                new Membership("f6", "A", "Berušky", true, "kg1", "MŠ Sluníčko"),   // inactive
                new Membership("f7", "D", "Skrytá", false, "kg2", "MŠ Pohádka")));
        when(queries.activeFamilies(any(), any())).thenReturn(Set.of("f1", "f2", "f3", "f4", "f5", "f7"));
        when(queries.challengePoints(any(), any())).thenReturn(Map.of(
                "f1", 100L, "f3", 50L, "f4", 50L, "f5", 20L, "f6", 1000L, "f7", 40L));
    }

    @Test
    void classScope() {
        List<LeaderboardEntryDto> rows = service.leaderboard("class", Instant.now());

        // A: (100 + 0) / 2 = 50 (f6 is inactive); B: (50 + 50) / 2 = 50; C: 50 / 1 = 50; E: 20; D hidden.
        assertThat(rows).extracting(LeaderboardEntryDto::id).containsExactly("A", "B", "C", "E");
        assertThat(rows).extracting(LeaderboardEntryDto::score).containsExactly(50L, 50L, 50L, 20L);
        assertThat(rows).extracting(LeaderboardEntryDto::rank).containsExactly(1, 1, 1, 4);
        assertThat(rows).extracting(LeaderboardEntryDto::activeFamilies).containsExactly(2, 2, 1, 1);
        assertThat(rows.get(0).kindergartenName()).isEqualTo("MŠ Sluníčko");
        assertThat(rows.get(0).scope()).isEqualTo("class");
    }

    @Test
    void kindergartenScope() {
        List<LeaderboardEntryDto> rows = service.leaderboard("kindergarten", Instant.now());

        // kg1: f1, f2, f3, f4 once → 200 / 4 = 50; kg2: f4, f5, f7 (hidden class still counts) → 110 / 3 ≈ 37.
        assertThat(rows).extracting(LeaderboardEntryDto::id).containsExactly("kg1", "kg2");
        assertThat(rows).extracting(LeaderboardEntryDto::score).containsExactly(50L, 37L);
        assertThat(rows).extracting(LeaderboardEntryDto::activeFamilies).containsExactly(4, 3);
        assertThat(rows).extracting(LeaderboardEntryDto::rank).containsExactly(1, 2);
        assertThat(rows.get(0).kindergartenName()).isNull();
    }

    @Test
    void smallGroupsAreHiddenButStillCountForTheirKindergarten() {
        LeaderboardService strict = new LeaderboardService(queries, 2);

        // C and E have one active family each → hidden; A and B stay, still tied.
        List<LeaderboardEntryDto> classes = strict.leaderboard("class", Instant.now());
        assertThat(classes).extracting(LeaderboardEntryDto::id).containsExactly("A", "B");
        assertThat(classes).extracting(LeaderboardEntryDto::rank).containsExactly(1, 1);

        // kg2 still averages f4 (class C), f5 (class E) and f7 (hidden class D): 110 / 3 ≈ 37.
        List<LeaderboardEntryDto> kgs = strict.leaderboard("kindergarten", Instant.now());
        assertThat(kgs).extracting(LeaderboardEntryDto::score).containsExactly(50L, 37L);
        assertThat(kgs).extracting(LeaderboardEntryDto::activeFamilies).containsExactly(4, 3);

        assertThat(new LeaderboardService(queries, 4).leaderboard("kindergarten", Instant.now()))
                .extracting(LeaderboardEntryDto::id).containsExactly("kg1");
    }

    @Test
    void unknownScopeIs400() {
        assertThatThrownBy(() -> service.leaderboard("family", Instant.now()))
                .isInstanceOf(ApiException.class).hasMessageContaining("scope");
    }
}
