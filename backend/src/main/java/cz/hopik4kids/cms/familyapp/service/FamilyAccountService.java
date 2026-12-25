package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.ProfileOutfit;
import cz.hopik4kids.cms.familyapp.domain.School;
import cz.hopik4kids.cms.familyapp.domain.SchoolKind;
import cz.hopik4kids.cms.familyapp.domain.WardrobeItem;
import cz.hopik4kids.cms.familyapp.domain.WardrobeSlot;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.ProfileOutfitRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.repository.WardrobeItemRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.ChildDto;
import cz.hopik4kids.cms.familyapp.web.dto.FamilyDto;
import cz.hopik4kids.cms.familyapp.web.dto.HouseholdDtos.Member;
import cz.hopik4kids.cms.familyapp.web.dto.MeDto;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.familyapp.web.dto.ParentDto;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.OutfitRequest;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.Profile;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.ProfileRequest;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.Wardrobe;
import cz.hopik4kids.cms.familyapp.web.dto.SchoolDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.EnumParser;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The signed-in household's own data: profiles (docs/app-v2.md §1, §4) and their outfits, the v1 children
 * endpoints (now child profiles), leaderboard opt-in and account deletion.
 */
@Service
public class FamilyAccountService {

    static final int NICKNAME_MAX = 24;
    static final int PUBLIC_NICKNAME_MAX = 40;
    static final int AVATAR_MAX = 64;
    static final int MAX_CHILDREN = 10;

    private final AppParentRepository parents;
    private final AppFamilyRepository families;
    private final AppProfileRepository profiles;
    private final SchoolRepository schools;
    private final ProfileOutfitRepository outfits;
    private final WardrobeItemRepository wardrobe;
    private final Profiles profileViews;
    private final AuditService audit;
    private final FamilyDeletion deletion;
    private final FamilyPremium premium;

    public FamilyAccountService(AppParentRepository parents, AppFamilyRepository families,
                                AppProfileRepository profiles, SchoolRepository schools,
                                ProfileOutfitRepository outfits, WardrobeItemRepository wardrobe,
                                Profiles profileViews, AuditService audit, FamilyDeletion deletion,
                                FamilyPremium premium) {
        this.parents = parents;
        this.families = families;
        this.profiles = profiles;
        this.schools = schools;
        this.outfits = outfits;
        this.wardrobe = wardrobe;
        this.profileViews = profileViews;
        this.audit = audit;
        this.deletion = deletion;
        this.premium = premium;
    }

    @Transactional(readOnly = true)
    public MeDto me(FamilyPrincipal p) {
        AppParent parent = parents.findById(p.parentId()).orElseThrow(FamilyAccountService::gone);
        List<AppProfile> all = profiles.findByFamilyIdOrderByCreatedAtAscIdAsc(p.familyId());
        List<Member> members = parents.findByFamilyIdOrderByCreatedAtAsc(p.familyId()).stream()
                .map(x -> new Member(x.getId(), x.getEmail(), x.getId().equals(p.parentId())))
                .toList();
        return new MeDto(ParentDto.from(parent), familyDto(family(p)), childDtos(all),
                profileViews.toDtos(all, p.parentId()), members);
    }

    // --- profiles (v2) ---

    /** Adult: one per signed-in parent (409 {@code ADULT_PROFILE_EXISTS}). Children: school optional, right kind. */
    @Transactional
    public Profile createProfile(FamilyPrincipal p, ProfileRequest req) {
        ProfileKind kind = parseKind(req == null ? null : req.kind());
        Input in = validate(kind, req.nickname(), req.avatar(), req.schoolId(), null);
        lockFamily(p);
        if (kind == ProfileKind.ADULT) {
            if (profiles.findByParentId(p.parentId()).isPresent()) {
                throw ApiException.conflict("ADULT_PROFILE_EXISTS", "Svůj profil už máte");
            }
        } else if (profiles.countByFamilyIdAndKindNot(p.familyId(), ProfileKind.ADULT) >= MAX_CHILDREN) {
            throw ApiException.badRequest("TOO_MANY_CHILDREN", "Víc dětí už přidat nejde");
        }
        AppProfile profile = new AppProfile();
        profile.setFamilyId(p.familyId());
        profile.setKind(kind);
        profile.setParentId(kind == ProfileKind.ADULT ? p.parentId() : null);
        apply(profile, in);
        return profileViews.toDto(profiles.saveAndFlush(profile), p.parentId());
    }

    /** {@code kind} can change between kindergarten and school, never from or to adult. */
    @Transactional
    public Profile updateProfile(FamilyPrincipal p, String id, ProfileRequest req) {
        AppProfile profile = editable(p, id);
        ProfileKind kind = parseKind(req == null ? null : req.kind());
        if ((kind == ProfileKind.ADULT) != (profile.getKind() == ProfileKind.ADULT)) {
            throw ApiException.badRequest("KIND_CHANGE_NOT_ALLOWED", "Dospělý profil nejde změnit na dětský ani naopak");
        }
        Input in = validate(kind, req.nickname(), req.avatar(), req.schoolId(), profile.getSchoolId());
        profile.setKind(kind);
        apply(profile, in);
        return profileViews.toDto(profiles.save(profile), p.parentId());
    }

    /** Not the household's last profile (409 {@code LAST_PROFILE}); another parent's adult profile is theirs (403). */
    @Transactional
    public void deleteProfile(FamilyPrincipal p, String id) {
        lockFamily(p);
        AppProfile profile = editable(p, id);
        if (profiles.countByFamilyId(p.familyId()) <= 1) {
            throw ApiException.conflict("LAST_PROFILE", "Aspoň jeden profil musí zůstat");
        }
        deletion.deleteProfile(profile);
    }

    /** One slot at a time; only items unlocked by the profile's level (403 {@code ITEM_LOCKED}). */
    @Transactional
    public Profile setOutfit(FamilyPrincipal p, String id, OutfitRequest req) {
        AppProfile profile = profileViews.own(p.familyId(), id);
        WardrobeSlot slot = EnumParser.parseRequired(WardrobeSlot.class, req == null ? null : req.slot(), "slot");
        String key = req.itemKey() == null || req.itemKey().isBlank() ? null : req.itemKey().trim();
        ProfileOutfit row = outfits.findByProfileIdAndSlot(profile.getId(), slot).orElse(null);
        if (key == null) {
            if (row != null) {
                outfits.delete(row);
                outfits.flush();
            }
            return profileViews.toDto(profile, p.parentId());
        }
        WardrobeItem item = wardrobe.findByKey(key).filter(WardrobeItem::isActive).filter(i -> i.getSlot() == slot)
                .orElseThrow(() -> ApiException.badRequest("INVALID_ITEM", "Tohle oblečení neznáme"));
        if (profile.getLevel() < item.getUnlockLevel()) {
            throw ApiException.forbidden("ITEM_LOCKED", "Odemkne se na úrovni " + item.getUnlockLevel());
        }
        if (row == null) {
            row = new ProfileOutfit();
            row.setProfileId(profile.getId());
            row.setSlot(slot);
        }
        row.setItemKey(key);
        outfits.saveAndFlush(row);
        return profileViews.toDto(profile, p.parentId());
    }

    @Transactional(readOnly = true)
    public Wardrobe wardrobe() {
        return new Wardrobe(wardrobe.findByActiveTrueOrderByUnlockLevelAscKeyAsc().stream()
                .map(i -> new cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.WardrobeItem(i.getKey(), i.getSlot().api(),
                        i.getName(), i.getUnlockLevel()))
                .toList());
    }

    // --- children (v1, now child profiles) ---

    @Transactional
    public ChildDto addChild(FamilyPrincipal p, NewChildRequest req) {
        if (req == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        Input in = validate(null, req.nickname(), req.avatar(), req.schoolId(), null);
        lockFamily(p);
        if (profiles.countByFamilyIdAndKindNot(p.familyId(), ProfileKind.ADULT) >= MAX_CHILDREN) {
            throw ApiException.badRequest("TOO_MANY_CHILDREN", "Víc dětí už přidat nejde");
        }
        AppProfile c = new AppProfile();
        c.setFamilyId(p.familyId());
        c.setKind(childKind(in.school(), ProfileKind.KINDERGARTEN));
        apply(c, in);
        return toChildDto(profiles.save(c), in.school());
    }

    /** 404 also when the child belongs to another family. A school that left the register may be kept, not picked. */
    @Transactional
    public ChildDto updateChild(FamilyPrincipal p, String childId, NewChildRequest req) {
        AppProfile c = child(p, childId);
        if (req == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        Input in = validate(null, req.nickname(), req.avatar(), req.schoolId(), c.getSchoolId());
        c.setKind(childKind(in.school(), c.getKind()));
        apply(c, in);
        return toChildDto(profiles.save(c), in.school());
    }

    /** 404 also when the child exists but belongs to another family (no ownership oracle). */
    @Transactional
    public void removeChild(FamilyPrincipal p, String childId) {
        lockFamily(p);
        deletion.deleteProfile(child(p, childId));
    }

    private AppProfile child(FamilyPrincipal p, String childId) {
        return profiles.findByIdAndFamilyId(childId, p.familyId()).filter(x -> x.getKind() != ProfileKind.ADULT)
                .orElseThrow(() -> ApiException.notFound("Dítě nenalezeno"));
    }

    /** v1 children have no kind: it follows the school (primary → school), else stays as it was. */
    private static ProfileKind childKind(School school, ProfileKind fallback) {
        if (school == null) {
            return fallback;
        }
        return school.getKind() == SchoolKind.PRIMARY ? ProfileKind.SCHOOL : ProfileKind.KINDERGARTEN;
    }

    // --- validation ---

    private record Input(String nickname, String avatar, School school) {
    }

    private static ProfileKind parseKind(String raw) {
        return EnumParser.parseRequired(ProfileKind.class, raw, "kind");
    }

    /**
     * {@code kind} null = v1 child (any school kind). Adult: no school. Kindergarten: a kindergarten or none,
     * school: a primary school or none (400 {@code INVALID_SCHOOL}).
     */
    private Input validate(ProfileKind kind, String rawNickname, String rawAvatar, String rawSchoolId,
                           String currentSchoolId) {
        String nickname = rawNickname == null ? "" : rawNickname.trim();
        if (nickname.isEmpty() || nickname.length() > NICKNAME_MAX) {
            throw ApiException.badRequest("INVALID_NICKNAME", "Přezdívka musí mít 1 až " + NICKNAME_MAX + " znaků");
        }
        String avatar = rawAvatar == null ? "" : rawAvatar.trim();
        if (avatar.isEmpty() || avatar.length() > AVATAR_MAX) {
            throw ApiException.badRequest("INVALID_AVATAR", "Vyberte prosím obrázek");
        }
        String schoolId = rawSchoolId == null || rawSchoolId.isBlank() ? null : rawSchoolId.trim();
        School school = null;
        if (schoolId != null) {
            if (kind == ProfileKind.ADULT) {
                throw ApiException.badRequest("INVALID_SCHOOL", "Dospělý profil školu nemá");
            }
            school = schools.findById(schoolId)
                    .filter(s -> s.isActive() || schoolId.equals(currentSchoolId))
                    .orElseThrow(() -> ApiException.badRequest("INVALID_SCHOOL", "Tuhle školu neznáme"));
            if (kind == ProfileKind.KINDERGARTEN && school.getKind() != SchoolKind.KINDERGARTEN) {
                throw ApiException.badRequest("INVALID_SCHOOL", "Pro školkový profil vyberte mateřskou školu");
            }
            if (kind == ProfileKind.SCHOOL && school.getKind() != SchoolKind.PRIMARY) {
                throw ApiException.badRequest("INVALID_SCHOOL", "Pro školní profil vyberte základní školu");
            }
        }
        return new Input(nickname, avatar, school);
    }

    private static void apply(AppProfile c, Input in) {
        c.setNickname(in.nickname());
        c.setAvatar(in.avatar());
        c.setSchoolId(in.school() == null ? null : in.school().getId());
    }

    /** My household's profile; another parent's adult profile only they can change (403 {@code NOT_MY_PROFILE}). */
    private AppProfile editable(FamilyPrincipal p, String id) {
        AppProfile profile = profileViews.own(p.familyId(), id);
        if (profile.getKind() == ProfileKind.ADULT && !p.parentId().equals(profile.getParentId())) {
            throw ApiException.forbidden("NOT_MY_PROFILE", "Profil jiného dospělého může upravit jen on sám");
        }
        return profile;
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
     * Account deletion (docs/family-app.md §4.6, docs/app-v2.md §3.6, required by the stores): removes the parent,
     * their sessions, push tokens, pending login codes, their adult profile and daily activity. When no other
     * parent remains, removes the household with its profiles, workouts, photos, reactions, reports, progress
     * and points ledger. Audit entry carries ids only.
     */
    @Transactional
    public void deleteAccount(FamilyPrincipal p) {
        AppParent parent = parents.findById(p.parentId()).orElseThrow(FamilyAccountService::gone);
        lockFamily(p);
        boolean familyDeleted = deletion.deleteParent(parent);
        audit.record("familyapp.account_delete", "AppParent", parent.getId(),
                "{\"familyId\":\"" + p.familyId() + "\",\"familyDeleted\":" + familyDeleted + "}");
    }

    // --- helpers ---

    private void lockFamily(FamilyPrincipal p) {
        families.lockById(p.familyId()).orElseThrow(FamilyAccountService::gone);
    }

    private AppFamily family(FamilyPrincipal p) {
        return families.findById(p.familyId()).orElseThrow(FamilyAccountService::gone);
    }

    private FamilyDto familyDto(AppFamily f) {
        List<String> parentIds = parents.findByFamilyIdOrderByCreatedAtAsc(f.getId()).stream()
                .map(AppParent::getId).toList();
        List<String> childIds = profiles.findByFamilyIdOrderByCreatedAtAscIdAsc(f.getId()).stream()
                .filter(x -> x.getKind() != ProfileKind.ADULT).map(AppProfile::getId).toList();
        return FamilyDto.from(f, parentIds, childIds, premium.status(f, Instant.now()));
    }

    private List<ChildDto> childDtos(List<AppProfile> all) {
        List<AppProfile> list = all.stream().filter(x -> x.getKind() != ProfileKind.ADULT).toList();
        Map<String, School> bySchool = new HashMap<>();
        schools.findAllById(list.stream().map(AppProfile::getSchoolId).filter(Objects::nonNull).distinct().toList())
                .forEach(s -> bySchool.put(s.getId(), s));
        return list.stream().map(c -> toChildDto(c, c.getSchoolId() == null ? null : bySchool.get(c.getSchoolId())))
                .toList();
    }

    static ChildDto toChildDto(AppProfile c, School school) {
        return new ChildDto(c.getId(), c.getFamilyId(), c.getNickname(), c.getAvatar(), c.getSchoolId(),
                school == null ? null : SchoolDto.from(school));
    }

    /** The session outlived its account (deleted meanwhile). */
    private static ApiException gone() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Účet už neexistuje, přihlaste se prosím znovu");
    }
}
