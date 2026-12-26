package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppCrew;
import cz.hopik4kids.cms.familyapp.domain.AppCrewMember;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.push.CrewAnnouncer;
import cz.hopik4kids.cms.familyapp.repository.AppCrewMemberRepository;
import cz.hopik4kids.cms.familyapp.repository.AppCrewRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.Crew;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.CrewMember;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.CrewPreview;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Crews ("parta", docs/family-app.md §4.11, docs/app-v2.md §1). Members are <b>profiles</b>: a profile can be in up
 * to {@code app.family.crew-max-per-family} crews (default 5) of up to {@link #MAX_MEMBERS} profiles each. The
 * creating profile owns a crew; its household manages it (kick, new code). When the owner leaves, the
 * longest-standing member takes over, and the last member leaving deletes the crew. Every change of a crew
 * takes its row lock first; a household's own changes take the household row lock, so double taps can't
 * exceed the per-profile limit. A household that has no profile in a crew gets 404 {@code CREW_NOT_FOUND}.
 */
@Service
public class CrewService {

    public static final int MAX_MEMBERS = 30;
    private static final int CODE_ATTEMPTS = 20;

    private final AppCrewRepository crews;
    private final AppCrewMemberRepository members;
    private final AppFamilyRepository families;
    private final AppProfileRepository profiles;
    private final Profiles profileLookup;
    private final FamilyActivityQueries queries;
    private final CrewCodeLimiter limiter;
    private final CrewAnnouncer announcer;
    private final int maxPerProfile;

    public CrewService(AppCrewRepository crews, AppCrewMemberRepository members, AppFamilyRepository families,
                       AppProfileRepository profiles, Profiles profileLookup, FamilyActivityQueries queries,
                       CrewCodeLimiter limiter, CrewAnnouncer announcer,
                       @Value("${app.family.crew-max-per-family:5}") int maxPerProfile) {
        this.crews = crews;
        this.members = members;
        this.families = families;
        this.profiles = profiles;
        this.profileLookup = profileLookup;
        this.queries = queries;
        this.limiter = limiter;
        this.announcer = announcer;
        this.maxPerProfile = Math.max(1, maxPerProfile);
    }

    /** The profile's crews, the one joined most recently last ({@code profileId} missing: v1 fallback). */
    @Transactional(readOnly = true)
    public List<Crew> list(FamilyPrincipal p, String profileId) {
        AppProfile profile = profileLookup.find(p, profileId).orElse(null);
        if (profile == null) {
            return List.of();
        }
        Instant now = Instant.now();
        return members.findByProfileIdOrderByCreatedAtAscIdAsc(profile.getId()).stream()
                .map(m -> crews.findById(m.getCrewId()).orElse(null))
                .filter(c -> c != null)
                .map(c -> toDto(c, p.familyId(), now))
                .toList();
    }

    @Transactional
    public Crew create(FamilyPrincipal p, String profileId, String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (!CrewNames.ALL.contains(name)) {
            throw ApiException.badRequest("INVALID_CREW_NAME", "Vyberte prosím jméno party ze seznamu");
        }
        lockFamily(p);
        AppProfile profile = profileLookup.require(p, profileId);
        checkLimit(profile.getId());
        AppCrew crew = new AppCrew();
        crew.setName(name);
        crew.setInviteCode(newCode());
        crew.setOwnerProfileId(profile.getId());
        crew = crews.save(crew);
        addMember(crew, profile.getId());
        return toDto(crew, p.familyId(), Instant.now());
    }

    @Transactional(readOnly = true)
    public CrewPreview preview(FamilyPrincipal p, String code) {
        limiter.check(p.familyId());
        AppCrew crew = byCode(code);
        return new CrewPreview(crew.getName(), (int) members.countByCrewId(crew.getId()), MAX_MEMBERS);
    }

    @Transactional
    public Crew join(FamilyPrincipal p, String profileId, String code) {
        limiter.check(p.familyId());
        AppCrew found = byCode(code);
        lockFamily(p);
        AppProfile profile = profileLookup.require(p, profileId);
        AppCrew crew = crews.lockById(found.getId()).orElseThrow(CrewService::notFound);
        if (members.findByCrewIdAndProfileId(crew.getId(), profile.getId()).isPresent()) {
            throw ApiException.conflict("ALREADY_IN_CREW", "V téhle partě už je");
        }
        if (members.countByCrewId(crew.getId()) >= MAX_MEMBERS) {
            throw ApiException.conflict("CREW_FULL", "Parta je plná, má už " + MAX_MEMBERS + " členů");
        }
        checkLimit(profile.getId());
        addMember(crew, profile.getId());
        announcer.joined(crew, profile);
        return toDto(crew, p.familyId(), Instant.now());
    }

    @Transactional
    public void leave(FamilyPrincipal p, String crewId, String profileId) {
        lockFamily(p);
        AppProfile profile = profileLookup.require(p, profileId);
        if (members.findByCrewIdAndProfileId(crewId, profile.getId()).isEmpty()) {
            throw notMember();
        }
        removeFromCrew(crewId, profile.getId());
    }

    /** Owner's household only; the owner profile itself leaves with Opustit partu (400 {@code CANNOT_REMOVE_SELF}). */
    @Transactional
    public void removeMember(FamilyPrincipal p, String crewId, String profileId) {
        AppCrew crew = ownCrewAsOwner(p, crewId);
        if (crew.getOwnerProfileId().equals(profileId)) {
            throw ApiException.badRequest("CANNOT_REMOVE_SELF", "Sami sebe odeberete tlačítkem Opustit partu");
        }
        AppCrewMember m = members.findByCrewIdAndProfileId(crew.getId(), profileId)
                .orElseThrow(() -> ApiException.notFound("Tenhle člen v partě není"));
        members.delete(m);
    }

    @Transactional
    public Crew rotateCode(FamilyPrincipal p, String crewId) {
        AppCrew crew = ownCrewAsOwner(p, crewId);
        crew.setInviteCode(newCode());
        crew = crews.save(crew);
        return toDto(crew, p.familyId(), Instant.now());
    }

    /** Crew of which some profile of the household is a member (crew leaderboard); 404 otherwise. */
    @Transactional(propagation = Propagation.MANDATORY)
    public AppCrew memberCrew(String familyId, String crewId) {
        if (crewId == null || crewId.isBlank() || !householdIn(familyId, crewId)) {
            throw notMember();
        }
        return crews.findById(crewId).orElseThrow(CrewService::notMember);
    }

    /** Profile deletion: the profile leaves every crew it is in. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeProfile(String profileId) {
        for (AppCrewMember m : members.findByProfileIdOrderByCreatedAtAscIdAsc(profileId)) {
            removeFromCrew(m.getCrewId(), profileId);
        }
    }

    /**
     * Takes a profile out of one crew (leave, profile/account deletion, admin): passes ownership to the
     * longest-standing remaining member, deletes the crew when nobody is left. False if it wasn't a member.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean removeFromCrew(String crewId, String profileId) {
        AppCrew crew = crews.lockById(crewId).orElse(null);
        AppCrewMember m = members.findByCrewIdAndProfileId(crewId, profileId).orElse(null);
        if (crew == null || m == null) {
            return false;
        }
        members.delete(m);
        members.flush();
        List<AppCrewMember> rest = members.findByCrewIdOrderByCreatedAtAscIdAsc(crewId);
        if (rest.isEmpty()) {
            crews.delete(crew);
        } else if (profileId.equals(crew.getOwnerProfileId())) {
            crew.setOwnerProfileId(rest.get(0).getProfileId());
            crews.save(crew);
        }
        crews.flush();
        return true;
    }

    /** Member profiles with this month's points and XP, most points first (ties: who joined first). */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<MemberInfo> memberInfos(AppCrew crew, Instant now) {
        List<AppCrewMember> list = members.findByCrewIdOrderByCreatedAtAscIdAsc(crew.getId());
        List<String> ids = list.stream().map(AppCrewMember::getProfileId).toList();
        LocalDate from = FamilyTime.today(now).withDayOfMonth(1);
        Map<String, Long> points = queries.challengePoints(from, from.plusMonths(1), ids);
        Map<String, Long> xp = queries.xp(from, from.plusMonths(1), ids);
        Map<String, AppProfile> byId = new HashMap<>();
        profiles.findAllById(ids).forEach(x -> byId.put(x.getId(), x));
        List<MemberInfo> out = new ArrayList<>(list.size());
        for (AppCrewMember m : list) {
            AppProfile pr = byId.get(m.getProfileId());
            if (pr == null) {
                continue;
            }
            out.add(new MemberInfo(pr.getId(), pr.getFamilyId(), pr.getNickname(), pr.getAvatar(), pr.getKind().api(),
                    pr.getId().equals(crew.getOwnerProfileId()), m.getCreatedAt(),
                    points.getOrDefault(pr.getId(), 0L), xp.getOrDefault(pr.getId(), 0L)));
        }
        out.sort(Comparator.comparingLong(MemberInfo::points).reversed());
        return out;
    }

    public record MemberInfo(String profileId, String familyId, String nickname, String avatar, String kind,
                             boolean owner, Instant joinedAt, long points, long xpThisMonth) {
    }

    /** Profiles of the household's crews (all crews of all its profiles), the household's own included. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Set<String> crewmates(String familyId) {
        List<String> own = profiles.findByFamilyIdOrderByCreatedAtAscIdAsc(familyId).stream()
                .map(AppProfile::getId).toList();
        if (own.isEmpty()) {
            return Set.of();
        }
        return members.findCrewmates(own).stream().collect(Collectors.toSet());
    }

    // --- helpers ---

    private boolean householdIn(String familyId, String crewId) {
        return members.findByCrewIdOrderByCreatedAtAscIdAsc(crewId).stream().anyMatch(m ->
                profiles.findById(m.getProfileId()).map(x -> x.getFamilyId().equals(familyId)).orElse(false));
    }

    private Crew toDto(AppCrew crew, String familyId, Instant now) {
        List<CrewMember> list = memberInfos(crew, now).stream()
                .map(m -> new CrewMember(m.profileId(), m.nickname(), m.avatar(), m.kind(), m.familyId().equals(familyId),
                        m.owner(), m.points(), m.xpThisMonth()))
                .toList();
        boolean owner = profiles.findById(crew.getOwnerProfileId()).map(x -> x.getFamilyId().equals(familyId)).orElse(false);
        return new Crew(crew.getId(), crew.getName(), crew.getInviteCode(), owner, list.size(), MAX_MEMBERS, list);
    }

    private void checkLimit(String profileId) {
        if (members.countByProfileId(profileId) >= maxPerProfile) {
            throw ApiException.conflict("CREW_LIMIT", "Víc než " + maxPerProfile + " part mít nejde");
        }
    }

    private void addMember(AppCrew crew, String profileId) {
        AppCrewMember m = new AppCrewMember();
        m.setCrewId(crew.getId());
        m.setProfileId(profileId);
        members.saveAndFlush(m);
    }

    /** 404 when the household isn't in the crew, 403 {@code NOT_CREW_OWNER} when it doesn't own it. */
    private AppCrew ownCrewAsOwner(FamilyPrincipal p, String crewId) {
        if (!householdIn(p.familyId(), crewId)) {
            throw notMember();
        }
        AppCrew crew = crews.lockById(crewId).orElseThrow(CrewService::notMember);
        boolean owner = profiles.findById(crew.getOwnerProfileId()).map(x -> x.getFamilyId().equals(p.familyId()))
                .orElse(false);
        if (!owner) {
            throw ApiException.forbidden("NOT_CREW_OWNER", "Tohle může jen zakladatel party");
        }
        return crew;
    }

    private AppCrew byCode(String code) {
        String normalized = CrewCodes.normalize(code);
        if (normalized == null) {
            throw notFound();
        }
        return crews.findByInviteCode(normalized).orElseThrow(CrewService::notFound);
    }

    private String newCode() {
        for (int i = 0; i < CODE_ATTEMPTS; i++) {
            String code = CrewCodes.generate();
            if (!crews.existsByInviteCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("No free crew code after " + CODE_ATTEMPTS + " attempts");
    }

    private void lockFamily(FamilyPrincipal p) {
        families.lockById(p.familyId()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED", "Účet už neexistuje, přihlaste se prosím znovu"));
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "CREW_NOT_FOUND", "Partu s tímhle kódem neznáme");
    }

    /** Same answer whether the crew doesn't exist or the household isn't in it (no membership oracle). */
    private static ApiException notMember() {
        return new ApiException(HttpStatus.NOT_FOUND, "CREW_NOT_FOUND", "Parta nenalezena");
    }
}
