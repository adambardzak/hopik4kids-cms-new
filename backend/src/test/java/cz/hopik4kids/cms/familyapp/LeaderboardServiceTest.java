package cz.hopik4kids.cms.familyapp;

import cz.hopik4kids.cms.familyapp.domain.AppChild;
import cz.hopik4kids.cms.familyapp.domain.AppCrew;
import cz.hopik4kids.cms.familyapp.domain.School;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.service.CrewService;
import cz.hopik4kids.cms.familyapp.service.CrewService.MemberInfo;
import cz.hopik4kids.cms.familyapp.service.FamilyActivityQueries;
import cz.hopik4kids.cms.familyapp.service.FamilyActivityQueries.SchoolMembership;
import cz.hopik4kids.cms.familyapp.service.LeaderboardService;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.CrewChild;
import cz.hopik4kids.cms.familyapp.web.dto.LeaderboardDto;
import cz.hopik4kids.cms.familyapp.web.dto.LeaderboardEntryDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Leaderboard math without a database: averages, ties, inactive families, threshold, crew ranking. */
class LeaderboardServiceTest {

    private final FamilyActivityQueries queries = mock(FamilyActivityQueries.class);
    private final AppChildRepository children = mock(AppChildRepository.class);
    private final SchoolRepository schools = mock(SchoolRepository.class);
    private final CrewService crewService = mock(CrewService.class);

    private LeaderboardService service(int minFamilies) {
        return new LeaderboardService(queries, children, schools, crewService, minFamilies);
    }

    private static AppChild child(String schoolId) {
        AppChild c = new AppChild();
        c.setSchoolId(schoolId);
        return c;
    }

    @BeforeEach
    void setUp() {
        School home = new School();
        ReflectionTestUtils.setField(home, "cityKey", "CZ0323-plzen");
        ReflectionTestUtils.setField(home, "city", "Plzeň");
        // f1 has a child without a school first, then one at A, and one at C.
        when(children.findByFamilyIdOrderByCreatedAtAsc("f1")).thenReturn(List.of(child(null), child("A"), child("C")));
        when(schools.findById("A")).thenReturn(Optional.of(home));
        // A: f1, f2, f6 (inactive); B: f3, f4; C: f1, f4 (f4 in two schools); D: f5 alone.
        when(queries.schoolMemberships("CZ0323-plzen")).thenReturn(List.of(
                new SchoolMembership("f1", "A", "MŠ Sluníčko", "Lazaretní 1"),
                new SchoolMembership("f2", "A", "MŠ Sluníčko", "Lazaretní 1"),
                new SchoolMembership("f6", "A", "MŠ Sluníčko", "Lazaretní 1"),
                new SchoolMembership("f3", "B", "ZŠ Podmostní", "Podmostní 1"),
                new SchoolMembership("f4", "B", "ZŠ Podmostní", "Podmostní 1"),
                new SchoolMembership("f1", "C", "MŠ Pohádka", null),
                new SchoolMembership("f4", "C", "MŠ Pohádka", null),
                new SchoolMembership("f5", "D", "ZŠ Malá", null)));
        when(queries.activeFamilies(any(), any())).thenReturn(Set.of("f1", "f2", "f3", "f4", "f5"));
        when(queries.challengePoints(any(), any())).thenReturn(Map.of(
                "f1", 100L, "f3", 50L, "f4", 50L, "f5", 20L, "f6", 1000L));
    }

    @Test
    void schoolScopeAveragesActiveFamiliesOfTheFirstChildsCity() {
        LeaderboardDto board = service(1).leaderboard("f1", "school", null, Instant.now());

        assertThat(board.scope()).isEqualTo("school");
        assertThat(board.title()).isEqualTo("Plzeň");
        // A: (100 + 0) / 2 = 50 (f6 inactive); B: (50 + 50) / 2 = 50; C: (100 + 50) / 2 = 75; D: 20.
        List<LeaderboardEntryDto> rows = board.entries();
        assertThat(rows).extracting(LeaderboardEntryDto::id).containsExactly("C", "A", "B", "D");
        assertThat(rows).extracting(LeaderboardEntryDto::score).containsExactly(75L, 50L, 50L, 20L);
        assertThat(rows).extracting(LeaderboardEntryDto::rank).containsExactly(1, 2, 2, 4);
        assertThat(rows).extracting(LeaderboardEntryDto::activeFamilies).containsExactly(2, 2, 2, 1);
        assertThat(rows).extracting(LeaderboardEntryDto::isMine).containsExactly(true, true, false, false);
        assertThat(rows.get(1).subtitle()).isEqualTo("Lazaretní 1");
        assertThat(rows.get(0).subtitle()).isNull();
    }

    @Test
    void smallSchoolsAreHidden() {
        List<LeaderboardEntryDto> rows = service(2).leaderboard("f1", "school", null, Instant.now()).entries();
        assertThat(rows).extracting(LeaderboardEntryDto::id).containsExactly("C", "A", "B");
        assertThat(service(3).leaderboard("f1", "school", null, Instant.now()).entries()).isEmpty();
    }

    @Test
    void noSchoolMeansNoCity() {
        when(children.findByFamilyIdOrderByCreatedAtAsc("f9")).thenReturn(List.of(child(null)));
        LeaderboardDto board = service(1).leaderboard("f9", "school", null, Instant.now());
        assertThat(board.title()).isNull();
        assertThat(board.entries()).isEmpty();
    }

    @Test
    void crewScopeRanksMemberFamiliesWithoutThreshold() {
        AppCrew crew = new AppCrew();
        crew.setName("Rychlí ježci");
        when(crewService.memberCrew("f1", "crew1")).thenReturn(crew);
        when(crewService.memberInfos(any(), any())).thenReturn(List.of(
                new MemberInfo("f2", false, Instant.now(), List.of(new CrewChild("Ema", "owl")), 80),
                new MemberInfo("f1", true, Instant.now(),
                        List.of(new CrewChild("Kuba", "fox"), new CrewChild("Ája", "cat")), 80),
                new MemberInfo("f3", false, Instant.now(), List.of(), 0)));

        LeaderboardDto board = service(3).leaderboard("f1", "crew", "crew1", Instant.now());
        assertThat(board.title()).isEqualTo("Rychlí ježci");
        assertThat(board.entries()).extracting(LeaderboardEntryDto::name)
                .containsExactly("Ema", "Kuba, Ája", "Člen party");
        assertThat(board.entries()).extracting(LeaderboardEntryDto::rank).containsExactly(1, 1, 3);
        assertThat(board.entries()).extracting(LeaderboardEntryDto::isMine).containsExactly(false, true, false);
        assertThat(board.entries()).extracting(LeaderboardEntryDto::activeFamilies).containsOnly(1);
        assertThat(board.entries()).extracting(LeaderboardEntryDto::subtitle).containsOnlyNulls();
    }

    @Test
    void unknownScopeIs400() {
        assertThatThrownBy(() -> service(1).leaderboard("f1", "class", null, Instant.now()))
                .isInstanceOf(ApiException.class).hasMessageContaining("scope");
    }
}
