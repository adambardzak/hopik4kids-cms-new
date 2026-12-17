package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppChild;
import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.School;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.ChildDto;
import cz.hopik4kids.cms.familyapp.web.dto.FamilyDto;
import cz.hopik4kids.cms.familyapp.web.dto.MeDto;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.familyapp.web.dto.ParentDto;
import cz.hopik4kids.cms.familyapp.web.dto.SchoolDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The signed-in family's own data: profile, children and their schools, leaderboard opt-in, account deletion. */
@Service
public class FamilyAccountService {

    static final int NICKNAME_MAX = 24;
    static final int PUBLIC_NICKNAME_MAX = 40;
    static final int AVATAR_MAX = 64;
    static final int MAX_CHILDREN = 10;

    private final AppParentRepository parents;
    private final AppFamilyRepository families;
    private final AppChildRepository children;
    private final SchoolRepository schools;
    private final AuditService audit;
    private final FamilyDeletion deletion;
    private final FamilyPremium premium;

    public FamilyAccountService(AppParentRepository parents, AppFamilyRepository families,
                                AppChildRepository children, SchoolRepository schools, AuditService audit,
                                FamilyDeletion deletion, FamilyPremium premium) {
        this.parents = parents;
        this.families = families;
        this.children = children;
        this.schools = schools;
        this.audit = audit;
        this.deletion = deletion;
        this.premium = premium;
    }

    @Transactional(readOnly = true)
    public MeDto me(FamilyPrincipal p) {
        AppParent parent = parents.findById(p.parentId()).orElseThrow(FamilyAccountService::gone);
        List<ChildDto> kids = childDtos(p.familyId());
        return new MeDto(ParentDto.from(parent), familyDto(family(p)), kids);
    }

    @Transactional
    public ChildDto addChild(FamilyPrincipal p, NewChildRequest req) {
        Input in = validate(req, null);
        family(p);
        if (children.countByFamilyId(p.familyId()) >= MAX_CHILDREN) {
            throw ApiException.badRequest("TOO_MANY_CHILDREN", "Víc dětí už přidat nejde");
        }
        AppChild c = new AppChild();
        c.setFamilyId(p.familyId());
        apply(c, in);
        return toDto(children.save(c), in.school());
    }

    /** 404 also when the child belongs to another family. A school that left the register may be kept, not picked. */
    @Transactional
    public ChildDto updateChild(FamilyPrincipal p, String childId, NewChildRequest req) {
        AppChild c = children.findByIdAndFamilyId(childId, p.familyId())
                .orElseThrow(() -> ApiException.notFound("Dítě nenalezeno"));
        Input in = validate(req, c.getSchoolId());
        apply(c, in);
        return toDto(children.save(c), in.school());
    }

    private record Input(String nickname, String avatar, School school) {
    }

    private Input validate(NewChildRequest req, String currentSchoolId) {
        if (req == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        String nickname = req.nickname() == null ? "" : req.nickname().trim();
        if (nickname.isEmpty() || nickname.length() > NICKNAME_MAX) {
            throw ApiException.badRequest("INVALID_NICKNAME", "Přezdívka musí mít 1 až " + NICKNAME_MAX + " znaků");
        }
        String avatar = req.avatar() == null ? "" : req.avatar().trim();
        if (avatar.isEmpty() || avatar.length() > AVATAR_MAX) {
            throw ApiException.badRequest("INVALID_AVATAR", "Vyberte prosím obrázek");
        }
        School school = null;
        String schoolId = req.schoolId() == null || req.schoolId().isBlank() ? null : req.schoolId().trim();
        if (schoolId != null) {
            school = schools.findById(schoolId)
                    .filter(s -> s.isActive() || schoolId.equals(currentSchoolId))
                    .orElseThrow(() -> ApiException.badRequest("INVALID_SCHOOL", "Tuhle školu neznáme"));
        }
        return new Input(nickname, avatar, school);
    }

    private static void apply(AppChild c, Input in) {
        c.setNickname(in.nickname());
        c.setAvatar(in.avatar());
        c.setSchoolId(in.school() == null ? null : in.school().getId());
    }

    /** 404 also when the child exists but belongs to another family (no ownership oracle). */
    @Transactional
    public void removeChild(FamilyPrincipal p, String childId) {
        AppChild c = children.findByIdAndFamilyId(childId, p.familyId())
                .orElseThrow(() -> ApiException.notFound("Dítě nenalezeno"));
        children.delete(c);
    }

    @Transactional
    public FamilyDto setLeaderboardOptIn(FamilyPrincipal p, Boolean optIn, String publicNickname) {
        if (optIn == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "optIn: je povinné");
        }
        String nick = publicNickname == null ? null : publicNickname.trim();
        if (nick != null && nick.isEmpty()) {
            nick = null;
        }
        if (nick != null && nick.length() > PUBLIC_NICKNAME_MAX) {
            throw ApiException.badRequest("INVALID_NICKNAME",
                    "Přezdívka může mít nejvýš " + PUBLIC_NICKNAME_MAX + " znaků");
        }
        AppFamily f = family(p);
        f.setLeaderboardOptIn(optIn);
        f.setPublicNickname(optIn ? nick : null);
        return familyDto(families.save(f));
    }

    /**
     * Account deletion (docs/family-app.md §4.6, required by the stores): removes the parent, their
     * sessions, push tokens and pending login codes. When no other parent remains, removes the family
     * with its children, progress, activity and points ledger. Audit entry carries ids only.
     */
    @Transactional
    public void deleteAccount(FamilyPrincipal p) {
        AppParent parent = parents.findById(p.parentId()).orElseThrow(FamilyAccountService::gone);
        boolean familyDeleted = deletion.deleteParent(parent);
        audit.record("familyapp.account_delete", "AppParent", parent.getId(),
                "{\"familyId\":\"" + p.familyId() + "\",\"familyDeleted\":" + familyDeleted + "}");
    }

    // --- helpers ---

    private AppFamily family(FamilyPrincipal p) {
        return families.findById(p.familyId()).orElseThrow(FamilyAccountService::gone);
    }

    private FamilyDto familyDto(AppFamily f) {
        List<String> parentIds = parents.findByFamilyIdOrderByCreatedAtAsc(f.getId()).stream()
                .map(AppParent::getId).toList();
        List<String> childIds = children.findByFamilyIdOrderByCreatedAtAsc(f.getId()).stream()
                .map(AppChild::getId).toList();
        return FamilyDto.from(f, parentIds, childIds, premium.status(f, Instant.now()));
    }

    private List<ChildDto> childDtos(String familyId) {
        List<AppChild> list = children.findByFamilyIdOrderByCreatedAtAsc(familyId);
        Map<String, School> bySchool = new HashMap<>();
        schools.findAllById(list.stream().map(AppChild::getSchoolId).filter(Objects::nonNull).distinct().toList())
                .forEach(s -> bySchool.put(s.getId(), s));
        return list.stream().map(c -> toDto(c, c.getSchoolId() == null ? null : bySchool.get(c.getSchoolId()))).toList();
    }

    static ChildDto toDto(AppChild c, School school) {
        return new ChildDto(c.getId(), c.getFamilyId(), c.getNickname(), c.getAvatar(), c.getSchoolId(),
                school == null ? null : SchoolDto.from(school));
    }

    /** The session outlived its account (deleted meanwhile). */
    private static ApiException gone() {
        return new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                "Účet už neexistuje, přihlaste se prosím znovu");
    }
}
