package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.core.repository.LocationRepository;
import cz.hopik4kids.cms.familyapp.domain.AppChild;
import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.KindergartenClass;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppLoginCodeRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.AppPushTokenRepository;
import cz.hopik4kids.cms.familyapp.repository.AppSessionRepository;
import cz.hopik4kids.cms.familyapp.repository.KindergartenClassRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.ChildDto;
import cz.hopik4kids.cms.familyapp.web.dto.FamilyDto;
import cz.hopik4kids.cms.familyapp.web.dto.MeDto;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.familyapp.web.dto.ParentDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The signed-in family's own data: profile, children, leaderboard opt-in, account deletion. */
@Service
public class FamilyAccountService {

    static final int NICKNAME_MAX = 24;
    static final int PUBLIC_NICKNAME_MAX = 40;
    static final int AVATAR_MAX = 64;
    static final int MAX_CHILDREN = 10;

    private final AppParentRepository parents;
    private final AppFamilyRepository families;
    private final AppChildRepository children;
    private final AppSessionRepository sessions;
    private final AppPushTokenRepository pushTokens;
    private final AppLoginCodeRepository loginCodes;
    private final KindergartenClassRepository classes;
    private final LocationRepository locations;
    private final AuditService audit;

    public FamilyAccountService(AppParentRepository parents, AppFamilyRepository families,
                                AppChildRepository children, AppSessionRepository sessions,
                                AppPushTokenRepository pushTokens, AppLoginCodeRepository loginCodes,
                                KindergartenClassRepository classes, LocationRepository locations,
                                AuditService audit) {
        this.parents = parents;
        this.families = families;
        this.children = children;
        this.sessions = sessions;
        this.pushTokens = pushTokens;
        this.loginCodes = loginCodes;
        this.classes = classes;
        this.locations = locations;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public MeDto me(FamilyPrincipal p) {
        AppParent parent = parents.findById(p.parentId()).orElseThrow(FamilyAccountService::gone);
        List<ChildDto> kids = childDtos(p.familyId());
        return new MeDto(ParentDto.from(parent), familyDto(family(p)), kids);
    }

    @Transactional
    public ChildDto addChild(FamilyPrincipal p, NewChildRequest req) {
        if (req == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        String nickname = req.nickname() == null ? "" : req.nickname().trim();
        if (nickname.isEmpty() || nickname.length() > NICKNAME_MAX) {
            throw ApiException.badRequest("INVALID_NICKNAME", "Přezdívka musí mít 1 až " + NICKNAME_MAX + " znaků");
        }
        String avatar = req.avatar() == null ? "" : req.avatar().trim();
        if (avatar.isEmpty() || avatar.length() > AVATAR_MAX) {
            throw ApiException.badRequest("INVALID_AVATAR", "Vyber prosím obrázek");
        }
        KindergartenClass cls = req.classId() == null ? null : classes.findById(req.classId()).orElse(null);
        Location kg = cls == null ? null : locations.findById(cls.getLocationId()).orElse(null);
        if (cls == null || !cls.isActive() || kg == null || !kg.isInFamilyApp()) {
            throw ApiException.badRequest("INVALID_CLASS", "Tuhle třídu v aplikaci nemáme");
        }
        if (req.kindergartenId() != null && !req.kindergartenId().equals(kg.getId())) {
            throw ApiException.badRequest("INVALID_CLASS", "Třída nepatří do vybrané školky");
        }
        family(p);
        if (children.countByFamilyId(p.familyId()) >= MAX_CHILDREN) {
            throw ApiException.badRequest("TOO_MANY_CHILDREN", "Víc dětí už přidat nejde");
        }
        AppChild c = new AppChild();
        c.setFamilyId(p.familyId());
        c.setNickname(nickname);
        c.setAvatar(avatar);
        c.setClassId(cls.getId());
        c = children.save(c);
        return toDto(c, kg.getId());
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
     * sessions, push tokens and pending login codes. When no other parent remains, removes the
     * children and the family too. Audit entry carries ids only, no personal data.
     */
    @Transactional
    public void deleteAccount(FamilyPrincipal p) {
        AppParent parent = parents.findById(p.parentId()).orElseThrow(FamilyAccountService::gone);
        sessions.deleteByParentId(parent.getId());
        pushTokens.deleteByParentId(parent.getId());
        loginCodes.deleteByEmail(parent.getEmail());
        parents.delete(parent);
        parents.flush();

        boolean familyDeleted = parents.countByFamilyId(p.familyId()) == 0;
        if (familyDeleted) {
            children.deleteByFamilyId(p.familyId());
            children.flush();
            families.deleteById(p.familyId());
        }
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
        return FamilyDto.from(f, parentIds, childIds);
    }

    private List<ChildDto> childDtos(String familyId) {
        Map<String, String> kgByClass = new HashMap<>();
        return children.findByFamilyIdOrderByCreatedAtAsc(familyId).stream()
                .map(c -> toDto(c, kgByClass.computeIfAbsent(c.getClassId(),
                        id -> classes.findById(id).map(KindergartenClass::getLocationId).orElse(null))))
                .toList();
    }

    private static ChildDto toDto(AppChild c, String kindergartenId) {
        return new ChildDto(c.getId(), c.getFamilyId(), c.getNickname(), c.getAvatar(), kindergartenId, c.getClassId());
    }

    /** The session outlived its account (deleted meanwhile). */
    private static ApiException gone() {
        return new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                "Účet už neexistuje, přihlas se prosím znovu");
    }
}
