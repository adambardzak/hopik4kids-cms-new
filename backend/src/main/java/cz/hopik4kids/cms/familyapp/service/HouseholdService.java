package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.AppHouseholdInvite;
import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppHouseholdInviteRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.DailyActivityRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.HouseholdDtos.Invite;
import cz.hopik4kids.cms.familyapp.web.dto.MeDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * More adults in one household (docs/app-v2.md §3.9). A parent creates an invite code; another signed-in adult
 * enters it and their household moves in: profiles, workouts, daily totals and redemptions. Joining is for an
 * adult who is alone in their household (else leave first). Leaving (or being removed by another adult of the
 * household) takes the adult to a new household of their own, with their adult profile and the workouts only it
 * took part in; workouts shared with others stay.
 */
@Service
public class HouseholdService {

    static final int MAX_PARENTS = 4;
    static final Duration INVITE_TTL = Duration.ofHours(24);

    private final AppHouseholdInviteRepository invites;
    private final AppFamilyRepository families;
    private final AppParentRepository parents;
    private final AppProfileRepository profiles;
    private final WorkoutRepository workouts;
    private final DailyActivityRepository activity;
    private final RedemptionRepository redemptions;
    private final CrewCodeLimiter limiter;
    private final FamilyAccountService account;
    private final AuditService audit;

    public HouseholdService(AppHouseholdInviteRepository invites, AppFamilyRepository families,
                            AppParentRepository parents, AppProfileRepository profiles, WorkoutRepository workouts,
                            DailyActivityRepository activity, RedemptionRepository redemptions,
                            CrewCodeLimiter limiter, FamilyAccountService account, AuditService audit) {
        this.invites = invites;
        this.families = families;
        this.parents = parents;
        this.profiles = profiles;
        this.workouts = workouts;
        this.activity = activity;
        this.redemptions = redemptions;
        this.limiter = limiter;
        this.account = account;
        this.audit = audit;
    }

    /** A fresh code, valid 24 h; the household's previous one stops working. Full household: 409. */
    @Transactional
    public Invite invite(FamilyPrincipal p) {
        lock(p.familyId());
        if (parents.countByFamilyId(p.familyId()) >= MAX_PARENTS) {
            throw full();
        }
        invites.deleteByFamilyId(p.familyId());
        String code;
        do {
            code = CrewCodes.generate();
        } while (invites.existsByCode(code));
        AppHouseholdInvite inv = new AppHouseholdInvite();
        inv.setFamilyId(p.familyId());
        inv.setCreatedByParentId(p.parentId());
        inv.setCode(code);
        inv.setExpiresAt(Instant.now().plus(INVITE_TTL));
        inv = invites.saveAndFlush(inv);
        return new Invite(inv.getCode(), inv.getExpiresAt());
    }

    /**
     * Moves my household into the invite's. Lookups share the crew code rate limit (codes have the same shape).
     * Both households are locked in id order, so two joins at once can't deadlock.
     */
    @Transactional
    public MeDto join(FamilyPrincipal p, String rawCode) {
        limiter.check(p.familyId());
        String code = CrewCodes.normalize(rawCode);
        AppHouseholdInvite inv = code == null ? null : invites.findByCode(code)
                .filter(x -> Instant.now().isBefore(x.getExpiresAt())).orElse(null);
        if (inv == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "INVITE_NOT_FOUND",
                    "Tenhle kód neplatí. Požádejte o nový, platí 24 hodin.");
        }
        String from = p.familyId();
        String to = inv.getFamilyId();
        if (from.equals(to)) {
            throw ApiException.conflict("ALREADY_MEMBER", "V téhle domácnosti už jste");
        }
        lock(from.compareTo(to) < 0 ? from : to);
        lock(from.compareTo(to) < 0 ? to : from);

        if (parents.countByFamilyId(from) > 1) {
            throw ApiException.conflict("LEAVE_FIRST", "Nejdřív opusťte domácnost, ve které teď jste");
        }
        if (parents.countByFamilyId(to) >= MAX_PARENTS) {
            throw full();
        }
        long children = profiles.countByFamilyIdAndKindNot(from, ProfileKind.ADULT)
                + profiles.countByFamilyIdAndKindNot(to, ProfileKind.ADULT);
        if (children > FamilyAccountService.MAX_CHILDREN) {
            throw ApiException.conflict("TOO_MANY_CHILDREN",
                    "Dohromady byste měli víc než " + FamilyAccountService.MAX_CHILDREN + " dětí");
        }
        AppFamily mine = families.findById(from).orElseThrow();
        Instant now = Instant.now();
        // A store subscription is tied to this household id; moving would lose it.
        if (mine.getPremiumStoreUntil() != null && mine.getPremiumStoreUntil().isAfter(now)) {
            throw ApiException.conflict("ACTIVE_SUBSCRIPTION",
                    "Máte aktivní předplatné. Připojte se, až skončí, nebo napište na info@hopik4kids.cz");
        }
        Instant manualUntil = mine.getPremiumManualUntil();

        workouts.clearExternalIdsTakenIn(from, to);
        workouts.moveFamily(from, to);
        profiles.moveFamily(from, to);
        activity.moveFamily(from, to);
        redemptions.moveFamily(from, to);
        invites.delete(invites.findById(inv.getId()).orElseThrow()); // single use

        AppParent me = parents.findById(p.parentId()).orElseThrow();
        me.setFamilyId(to);
        parents.saveAndFlush(me);
        AppFamily target = families.findById(to).orElseThrow();
        if (manualUntil != null && (target.getPremiumManualUntil() == null
                || manualUntil.isAfter(target.getPremiumManualUntil()))) {
            target.setPremiumManualUntil(manualUntil);
            families.save(target);
        }
        families.deleteById(from);
        families.flush();
        audit.record("familyapp.household_join", "AppParent", me.getId(),
                "{\"from\":\"" + from + "\",\"to\":\"" + to + "\"}");
        return account.me(new FamilyPrincipal(p.parentId(), to, p.sessionId()));
    }

    /**
     * An adult leaves (themselves) or is removed (by another adult of the household); the last one can't (409
     * {@code LAST_PARENT}, delete the account instead). Their open invite stops working.
     */
    @Transactional
    public void removeMember(FamilyPrincipal p, String parentId) {
        lock(p.familyId());
        AppParent leaving = parents.findById(parentId == null ? "" : parentId)
                .filter(x -> x.getFamilyId().equals(p.familyId()))
                .orElseThrow(() -> ApiException.notFound("Člen domácnosti nenalezen"));
        if (parents.countByFamilyId(p.familyId()) <= 1) {
            throw ApiException.conflict("LAST_PARENT", "Jste v domácnosti sami. Pokud chcete odejít, smažte účet.");
        }
        String from = p.familyId();
        String to = families.saveAndFlush(new AppFamily()).getId();
        invites.deleteByFamilyId(from);
        profiles.findByParentId(leaving.getId()).ifPresent(profile -> {
            workouts.moveOnlyOfProfile(from, profile.getId(), to);
            redemptions.moveProfile(profile.getId(), to);
            profile.setFamilyId(to);
            profiles.saveAndFlush(profile);
        });
        activity.moveParent(leaving.getId(), to);
        AppParent moved = parents.findById(leaving.getId()).orElseThrow();
        moved.setFamilyId(to);
        parents.saveAndFlush(moved);
        audit.record("familyapp.household_leave", "AppParent", leaving.getId(),
                "{\"from\":\"" + from + "\",\"to\":\"" + to + "\",\"byParentId\":\"" + p.parentId() + "\"}");
    }

    private void lock(String familyId) {
        families.lockById(familyId).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED", "Účet už neexistuje, přihlaste se prosím znovu"));
    }

    private static ApiException full() {
        return ApiException.conflict("HOUSEHOLD_FULL", "V domácnosti může být nejvýš " + MAX_PARENTS + " dospělí");
    }
}
