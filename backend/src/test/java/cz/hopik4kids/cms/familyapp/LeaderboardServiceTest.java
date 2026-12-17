package cz.hopik4kids.cms.familyapp;

import cz.hopik4kids.cms.familyapp.domain.AppCrew;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.School;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.CrewService;
import cz.hopik4kids.cms.familyapp.service.CrewService.MemberInfo;
import cz.hopik4kids.cms.familyapp.service.FamilyActivityQueries;
import cz.hopik4kids.cms.familyapp.service.FamilyActivityQueries.SchoolMembership;
import cz.hopik4kids.cms.familyapp.service.LeaderboardService;
import cz.hopik4kids.cms.familyapp.service.Profiles;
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

/** Leaderboard math without a database: averages per active profile, ties, threshold, crew ranking by points/XP. */
class LeaderboardServiceTest {

    private final FamilyActivityQueries queries = mock(FamilyActivityQueries.class);
    private final AppProfileRepository profiles = mock(AppProfileRepository.class);
    private final SchoolRepository schools = mock(SchoolRepository.class);
    private final CrewService crewService = mock(CrewService.class);
    private final Profiles profileLookup = mock(Profiles.class);

    private static final FamilyPrincipal F1 = new FamilyPrincipal("parent1", "f1", "s1");

    private LeaderboardService service(int minActive) {
        return new LeaderboardService(queries, profiles, schools, crewService, profileLookup, minActive);
    }

    private static AppProfile profile(String id, ProfileKind kind, String schoolId) {
        AppProfile p = new AppProfile();
        p.setId(id);
        p.setFamilyId("f1");
        p.setKind(kind);
        p.setSchoolId(schoolId);
        return p;
    }

    private static School school(String id, String city) {
        School s = new School();
        ReflectionTestUtils.setField(s, "id", id);
        ReflectionTestUtils.setField(s, "cityKey", "CZ0323-plzen");
        ReflectionTestUtils.setField(s, "city", city);
        return s;
    }

    @BeforeEach
    void setUp() {
        // f1: an adult, a child without a school, one at A, one at C.
        when(profiles.findByFamilyIdOrderByCreatedAtAscIdAsc("f1")).thenReturn(List.of(
                profile("adult1", ProfileKind.ADULT, null), profile("p1x", ProfileKind.KINDERGARTEN, null),
                profile("p1a", ProfileKind.KINDERGARTEN, "A"), profile("p1c", ProfileKind.KINDERGARTEN, "C")));
        when(schools.findById("A")).thenReturn(Optional.of(school("A", "Plzeň")));
        when(schools.findById("C")).thenReturn(Optional.of(school("C", "Plzeň")));
        // A: p1a, p2, p6 (inactive); B: p3, p4b; C: p1c, p4c; D: p5 alone.
        when(queries.schoolMemberships("CZ0323-plzen")).thenReturn(List.of(
                new SchoolMembership("p1a", "f1", "A", "MŠ Sluníčko", "Lazaretní 1"),
                new SchoolMembership("p2", "f2", "A", "MŠ Sluníčko", "Lazaretní 1"),
                new SchoolMembership("p6", "f6", "A", "MŠ Sluníčko", "Lazaretní 1"),
                new SchoolMembership("p3", "f3", "B", "ZŠ Podmostní", "Podmostní 1"),
                new SchoolMembership("p4b", "f4", "B", "ZŠ Podmostní", "Podmostní 1"),
                new SchoolMembership("p1c", "f1", "C", "MŠ Pohádka", null),
                new SchoolMembership("p4c", "f4", "C", "MŠ Pohádka", null),
                new SchoolMembership("p5", "f5", "D", "ZŠ Malá", null)));
        when(queries.activeProfiles(any(), any())).thenReturn(Set.of("p1a", "p1c", "p2", "p3", "p4b", "p4c", "p5"));
        when(queries.challengePoints(any(), any())).thenReturn(Map.of(
                "p1a", 100L, "p1c", 100L, "p3", 50L, "p4b", 50L, "p4c", 50L, "p5", 20L, "p6", 1000L));
    }

    @Test
    void schoolScopeAveragesActiveProfilesOfTheFirstChildsCity() {
        LeaderboardDto board = service(1).leaderboard(F1, "school", null, null, null, Instant.now());

        assertThat(board.scope()).isEqualTo("school");
        assertThat(board.title()).isEqualTo("Plzeň");
        // A: (100 + 0) / 2 = 50 (p6 inactive); B: (50 + 50) / 2 = 50; C: (100 + 50) / 2 = 75; D: 20.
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
    void schoolScopeForOneProfileMarksOnlyItsSchool() {
        when(profileLookup.own("f1", "p1c")).thenReturn(profile("p1c", ProfileKind.KINDERGARTEN, "C"));
        when(profileLookup.own("f1", "adult1")).thenReturn(profile("adult1", ProfileKind.ADULT, null));

        List<LeaderboardEntryDto> rows = service(1).leaderboard(F1, "school", null, null, "p1c", Instant.now()).entries();
        assertThat(rows).extracting(LeaderboardEntryDto::isMine).containsExactly(true, false, false, false);

        LeaderboardDto adult = service(1).leaderboard(F1, "school", null, null, "adult1", Instant.now());
        assertThat(adult.title()).isNull();
        assertThat(adult.entries()).isEmpty();
    }

    @Test
    void smallSchoolsAreHidden() {
        List<LeaderboardEntryDto> rows = service(2).leaderboard(F1, "school", null, null, null, Instant.now()).entries();
        assertThat(rows).extracting(LeaderboardEntryDto::id).containsExactly("C", "A", "B");
        assertThat(service(3).leaderboard(F1, "school", null, null, null, Instant.now()).entries()).isEmpty();
    }

    @Test
    void noSchoolMeansNoCity() {
        FamilyPrincipal f9 = new FamilyPrincipal("parent9", "f9", "s9");
        when(profiles.findByFamilyIdOrderByCreatedAtAscIdAsc("f9"))
                .thenReturn(List.of(profile("p9", ProfileKind.KINDERGARTEN, null)));
        LeaderboardDto board = service(1).leaderboard(f9, "school", null, null, null, Instant.now());
        assertThat(board.title()).isNull();
        assertThat(board.entries()).isEmpty();
    }

    @Test
    void crewScopeRanksMemberProfilesByPointsOrXpWithoutThreshold() {
        AppCrew crew = new AppCrew();
        crew.setName("Rychlí ježci");
        when(crewService.memberCrew("f1", "crew1")).thenReturn(crew);
        when(crewService.memberInfos(any(), any())).thenReturn(List.of(
                new MemberInfo("p2", "f2", "Ema", "owl", "kindergarten", false, Instant.now(), 80, 10),
                new MemberInfo("p1a", "f1", "Kuba", "fox", "kindergarten", true, Instant.now(), 80, 300),
                new MemberInfo("p3", "f3", "Ája", "cat", "school", false, Instant.now(), 0, 120)));

        LeaderboardDto board = service(3).leaderboard(F1, "crew", "crew1", null, null, Instant.now());
        assertThat(board.title()).isEqualTo("Rychlí ježci");
        assertThat(board.entries()).extracting(LeaderboardEntryDto::name).containsExactly("Ema", "Kuba", "Ája");
        assertThat(board.entries()).extracting(LeaderboardEntryDto::rank).containsExactly(1, 1, 3);
        assertThat(board.entries()).extracting(LeaderboardEntryDto::isMine).containsExactly(false, true, false);
        assertThat(board.entries()).extracting(LeaderboardEntryDto::activeFamilies).containsOnly(1);
        assertThat(board.entries()).extracting(LeaderboardEntryDto::subtitle).containsOnlyNulls();

        LeaderboardDto xp = service(3).leaderboard(F1, "crew", "crew1", "xp", null, Instant.now());
        assertThat(xp.entries()).extracting(LeaderboardEntryDto::id).containsExactly("p1a", "p3", "p2");
        assertThat(xp.entries()).extracting(LeaderboardEntryDto::score).containsExactly(300L, 120L, 10L);
        assertThatThrownBy(() -> service(3).leaderboard(F1, "crew", "crew1", "steps", null, Instant.now()))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void unknownScopeIs400() {
        assertThatThrownBy(() -> service(1).leaderboard(F1, "class", null, null, null, Instant.now()))
                .isInstanceOf(ApiException.class).hasMessageContaining("scope");
    }
}
