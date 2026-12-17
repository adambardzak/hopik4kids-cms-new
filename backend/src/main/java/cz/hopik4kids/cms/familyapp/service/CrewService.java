package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppCrew;
import cz.hopik4kids.cms.familyapp.domain.AppCrewMember;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
import cz.hopik4kids.cms.familyapp.repository.AppCrewMemberRepository;
import cz.hopik4kids.cms.familyapp.repository.AppCrewRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.Crew;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.CrewChild;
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
import java.util.List;
import java.util.Map;

/**
 * Crews ("parta", docs/family-app.md §4.11). A family can be in up to {@code app.family.crew-max-per-family}
 * crews (default 5) of up to {@link #MAX_MEMBERS} families each. The creator owns a crew; when the owner
 * leaves, the longest-standing member takes over, and the last member leaving deletes the crew. Every
 * change of a crew takes its row lock first; a family's own changes take the family row lock, so double
 * taps can't exceed the per-family limit. A member with no children is fine ({@code children: []}).
 */
@Service
public class CrewService {

    public static final int MAX_MEMBERS = 30;
    private static final int CODE_ATTEMPTS = 20;

    private final AppCrewRepository crews;
    private final AppCrewMemberRepository members;
    private final AppFamilyRepository families;
    private final AppChildRepository children;
    private final FamilyActivityQueries queries;
    private final CrewCodeLimiter limiter;
    private final int maxPerFamily;

    public CrewService(AppCrewRepository crews, AppCrewMemberRepository members, AppFamilyRepository families,
                       AppChildRepository children, FamilyActivityQueries queries, CrewCodeLimiter limiter,
                       @Value("${app.family.crew-max-per-family:5}") int maxPerFamily) {
        this.crews = crews;
        this.members = members;
        this.families = families;
        this.children = children;
        this.queries = queries;
        this.limiter = limiter;
        this.maxPerFamily = Math.max(1, maxPerFamily);
    }

    /** The family's crews, the one joined most recently last. */
    @Transactional(readOnly = true)
    public List<Crew> list(FamilyPrincipal p) {
        Instant now = Instant.now();
        return members.findByFamilyIdOrderByCreatedAtAscIdAsc(p.familyId()).stream()
                .map(m -> crews.findById(m.getCrewId()).orElse(null))
                .filter(c -> c != null)
                .map(c -> toDto(c, p.familyId(), now))
                .toList();
    }

    @Transactional
    public Crew create(FamilyPrincipal p, String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (!CrewNames.ALL.contains(name)) {
            throw ApiException.badRequest("INVALID_CREW_NAME", "Vyberte prosím jméno party ze seznamu");
        }
        lockFamily(p);
        checkLimit(p.familyId());
        AppCrew crew = new AppCrew();
        crew.setName(name);
        crew.setInviteCode(newCode());
        crew.setOwnerFamilyId(p.familyId());
        crew = crews.save(crew);
        addMember(crew, p.familyId());
        return toDto(crew, p.familyId(), Instant.now());
    }

    @Transactional(readOnly = true)
    public CrewPreview preview(FamilyPrincipal p, String code) {
        limiter.check(p.familyId());
        AppCrew crew = byCode(code);
        return new CrewPreview(crew.getName(), (int) members.countByCrewId(crew.getId()), MAX_MEMBERS);
    }

    @Transactional
    public Crew join(FamilyPrincipal p, String code) {
        limiter.check(p.familyId());
        AppCrew found = byCode(code);
        lockFamily(p);
        AppCrew crew = crews.lockById(found.getId()).orElseThrow(CrewService::notFound);
        if (members.findByCrewIdAndFamilyId(crew.getId(), p.familyId()).isPresent()) {
            throw ApiException.conflict("ALREADY_IN_CREW", "V téhle partě už jste");
        }
        if (members.countByCrewId(crew.getId()) >= MAX_MEMBERS) {
            throw ApiException.conflict("CREW_FULL", "Parta je plná, má už " + MAX_MEMBERS + " členů");
        }
        checkLimit(p.familyId());
        addMember(crew, p.familyId());
        return toDto(crew, p.familyId(), Instant.now());
    }

    @Transactional
    public void leave(FamilyPrincipal p, String crewId) {
        lockFamily(p);
        membership(p, crewId);
        removeFromCrew(crewId, p.familyId());
    }

    @Transactional
    public void removeMember(FamilyPrincipal p, String crewId, String familyId) {
        AppCrew crew = ownCrewAsOwner(p, crewId);
        if (p.familyId().equals(familyId)) {
            throw ApiException.badRequest("CANNOT_REMOVE_SELF", "Sami sebe odeberete tlačítkem Opustit partu");
        }
        AppCrewMember m = members.findByCrewIdAndFamilyId(crew.getId(), familyId)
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

    /** Crew of a member (crew leaderboard); 404 when the family isn't in it. */
    @Transactional(propagation = Propagation.MANDATORY)
    public AppCrew memberCrew(String familyId, String crewId) {
        if (crewId == null || crewId.isBlank()
                || members.findByCrewIdAndFamilyId(crewId, familyId).isEmpty()) {
            throw notMember();
        }
        return crews.findById(crewId).orElseThrow(CrewService::notMember);
    }

    /** Account deletion: the family leaves every crew it is in. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeFamily(String familyId) {
        for (AppCrewMember m : members.findByFamilyIdOrderByCreatedAtAscIdAsc(familyId)) {
            removeFromCrew(m.getCrewId(), familyId);
        }
    }

    /**
     * Takes the family out of one crew (leave, account deletion, admin): passes ownership to the
     * longest-standing remaining member, deletes the crew when nobody is left. False if it wasn't a member.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean removeFromCrew(String crewId, String familyId) {
        AppCrew crew = crews.lockById(crewId).orElse(null);
        AppCrewMember m = members.findByCrewIdAndFamilyId(crewId, familyId).orElse(null);
        if (crew == null || m == null) {
            return false;
        }
        members.delete(m);
        members.flush();
        List<AppCrewMember> rest = members.findByCrewIdOrderByCreatedAtAscIdAsc(crewId);
        if (rest.isEmpty()) {
            crews.delete(crew);
        } else if (familyId.equals(crew.getOwnerFamilyId())) {
            crew.setOwnerFamilyId(rest.get(0).getFamilyId());
            crews.save(crew);
        }
        crews.flush();
        return true;
    }

    /** Members with their children and this month's points, highest first (ties: who joined first). */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<MemberInfo> memberInfos(AppCrew crew, Instant now) {
        List<AppCrewMember> list = members.findByCrewIdOrderByCreatedAtAscIdAsc(crew.getId());
        LocalDate from = FamilyTime.today(now).withDayOfMonth(1);
        Map<String, Long> points = queries.challengePoints(from, from.plusMonths(1),
                list.stream().map(AppCrewMember::getFamilyId).toList());
        List<MemberInfo> out = new ArrayList<>(list.size());
        for (AppCrewMember m : list) {
            List<CrewChild> kids = children.findByFamilyIdOrderByCreatedAtAsc(m.getFamilyId()).stream()
                    .map(c -> new CrewChild(c.getNickname(), c.getAvatar())).toList();
            out.add(new MemberInfo(m.getFamilyId(), m.getFamilyId().equals(crew.getOwnerFamilyId()),
                    m.getCreatedAt(), kids, points.getOrDefault(m.getFamilyId(), 0L)));
        }
        out.sort(Comparator.comparingLong(MemberInfo::points).reversed());
        return out;
    }

    public record MemberInfo(String familyId, boolean owner, Instant joinedAt, List<CrewChild> children, long points) {

        /** Children's nicknames joined with ", " (crew leaderboard name); a member without children gets a neutral label. */
        public String nicknames() {
            return children.isEmpty() ? "Člen party"
                    : String.join(", ", children.stream().map(CrewChild::nickname).toList());
        }
    }

    // --- helpers ---

    private Crew toDto(AppCrew crew, String me, Instant now) {
        List<CrewMember> list = memberInfos(crew, now).stream()
                .map(m -> new CrewMember(m.familyId(), m.familyId().equals(me), m.owner(), m.children(), m.points()))
                .toList();
        return new Crew(crew.getId(), crew.getName(), crew.getInviteCode(), me.equals(crew.getOwnerFamilyId()),
                list.size(), MAX_MEMBERS, list);
    }

    private void checkLimit(String familyId) {
        if (members.countByFamilyId(familyId) >= maxPerFamily) {
            throw ApiException.conflict("CREW_LIMIT", "Víc než " + maxPerFamily + " part mít nejde");
        }
    }

    private void addMember(AppCrew crew, String familyId) {
        AppCrewMember m = new AppCrewMember();
        m.setCrewId(crew.getId());
        m.setFamilyId(familyId);
        members.saveAndFlush(m);
    }

    private AppCrewMember membership(FamilyPrincipal p, String crewId) {
        return members.findByCrewIdAndFamilyId(crewId, p.familyId()).orElseThrow(CrewService::notMember);
    }

    private AppCrew ownCrewAsOwner(FamilyPrincipal p, String crewId) {
        membership(p, crewId);
        AppCrew crew = crews.lockById(crewId).orElseThrow(CrewService::notMember);
        if (!p.familyId().equals(crew.getOwnerFamilyId())) {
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

    /** Same answer whether the crew doesn't exist or the family isn't in it (no membership oracle). */
    private static ApiException notMember() {
        return new ApiException(HttpStatus.NOT_FOUND, "CREW_NOT_FOUND", "Parta nenalezena");
    }
}
