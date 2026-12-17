package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.School;
import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutParticipantRepository;
import cz.hopik4kids.cms.familyapp.repository.AppCrewMemberRepository;
import cz.hopik4kids.cms.familyapp.repository.AppCrewRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeRepository;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.repository.SchoolRepository;
import cz.hopik4kids.cms.familyapp.repository.SubscriptionEventRepository;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.ProfileRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.CrewInfo;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.FamilyDetail;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.FamilyRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.LedgerRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.ParentRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.ProgressRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.SubscriptionEventRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.SubscriptionInfo;
import cz.hopik4kids.cms.familyapp.web.dto.SubscriptionDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.kernel.web.PageResponse;
import cz.hopik4kids.cms.usersrbac.domain.User;
import cz.hopik4kids.cms.usersrbac.repository.UserRepository;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Admin "Domácnosti" (docs/family-app.md §6, docs/app-v2.md §5): search, detail with profiles (XP, level, points)
 * and workouts, points adjustment per profile, free access, deletion.
 */
@Service
public class AdminFamilyService {

    static final int MAX_ADJUST = 100_000;
    static final int MAX_PREMIUM_NOTE = 500;
    static final int MAX_PREMIUM_YEARS = 5;

    private final AppFamilyRepository families;
    private final AppParentRepository parents;
    private final AppProfileRepository profiles;
    private final WorkoutRepository workouts;
    private final WorkoutParticipantRepository participants;
    private final AdminWorkoutService adminWorkouts;
    private final SchoolRepository schools;
    private final AppCrewMemberRepository crewMembers;
    private final AppCrewRepository crews;
    private final ChallengeRepository challenges;
    private final ChallengeProgressRepository progress;
    private final PointsLedgerRepository ledger;
    private final PointsService points;
    private final FamilyDeletion deletion;
    private final AuditService audit;
    private final UserRepository users;
    private final FamilyPremium premium;
    private final SubscriptionEventRepository subscriptionEvents;

    public AdminFamilyService(AppFamilyRepository families, AppParentRepository parents, AppProfileRepository profiles,
                              SchoolRepository schools, AppCrewMemberRepository crewMembers, AppCrewRepository crews,
                              ChallengeRepository challenges, ChallengeProgressRepository progress,
                              PointsLedgerRepository ledger, PointsService points, FamilyDeletion deletion,
                              AuditService audit, UserRepository users, FamilyPremium premium,
                              SubscriptionEventRepository subscriptionEvents, WorkoutRepository workouts,
                              WorkoutParticipantRepository participants, AdminWorkoutService adminWorkouts) {
        this.workouts = workouts;
        this.participants = participants;
        this.adminWorkouts = adminWorkouts;
        this.families = families;
        this.parents = parents;
        this.profiles = profiles;
        this.schools = schools;
        this.crewMembers = crewMembers;
        this.crews = crews;
        this.challenges = challenges;
        this.progress = progress;
        this.ledger = ledger;
        this.points = points;
        this.deletion = deletion;
        this.audit = audit;
        this.users = users;
        this.premium = premium;
        this.subscriptionEvents = subscriptionEvents;
    }

    /**
     * Families whose parent e-mail contains {@code email} (case-insensitive in SQL), newest first.
     * {@code page} is 1-based; {@code pageSize} 1..200 (default 50).
     */
    @Transactional(readOnly = true)
    public PageResponse<FamilyRow> search(String email, Integer page, Integer pageSize) {
        int size = pageSize == null ? 50 : Math.max(1, Math.min(200, pageSize));
        int pg = page == null ? 1 : Math.max(1, page);
        String q = email == null ? "" : email.trim();
        PageRequest req = PageRequest.of(pg - 1, size);
        Page<AppFamily> result = q.isEmpty() ? families.findAllByOrderByCreatedAtDesc(req)
                : families.searchByParentEmail(likeEscape(q), req);
        Instant now = Instant.now();
        List<FamilyRow> items = result.getContent().stream()
                .map(f -> {
                    SubscriptionDto sub = premium.status(f, now);
                    return new FamilyRow(f.getId(), emails(f.getId()),
                            (int) profiles.countByFamilyIdAndKindNot(f.getId(), ProfileKind.ADULT),
                            (int) profiles.countByFamilyId(f.getId()), ledger.familyBalance(f.getId()),
                            f.getCreatedAt(), sub.active(), sub.source());
                })
                .toList();
        return new PageResponse<>(items, result.getTotalElements(), pg, size);
    }

    private static String likeEscape(String q) {
        return q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    @Transactional(readOnly = true)
    public FamilyDetail detail(String id) {
        AppFamily f = family(id);
        Map<String, String> challengeTitles = new HashMap<>();
        java.util.function.Function<String, String> title = cid -> cid == null ? null
                : challengeTitles.computeIfAbsent(cid, k -> challenges.findById(k).map(Challenge::getTitle).orElse(null));

        List<AppParent> parentList = parents.findByFamilyIdOrderByCreatedAtAsc(id);
        Map<String, String> emailById = new HashMap<>();
        parentList.forEach(p -> emailById.put(p.getId(), p.getEmail()));
        List<ParentRow> parentRows = parentList.stream()
                .map(p -> new ParentRow(p.getId(), p.getEmail(), p.getCreatedAt(), p.getLastSeenAt())).toList();
        List<AppProfile> all = profiles.findByFamilyIdOrderByCreatedAtAscIdAsc(id);
        Map<String, String> nick = new HashMap<>();
        all.forEach(p -> nick.put(p.getId(), p.getNickname()));
        List<ProfileRow> profileRows = all.stream().map(p -> {
            School s = p.getSchoolId() == null ? null : schools.findById(p.getSchoolId()).orElse(null);
            return new ProfileRow(p.getId(), p.getKind().api(), p.getNickname(), p.getAvatar(),
                    p.getParentId() == null ? null : emailById.get(p.getParentId()),
                    s == null ? null : s.getId(), s == null ? null : s.getName(), s == null ? null : s.getKind().api(),
                    s == null ? null : s.getStreet(), s == null ? null : s.getCity(), p.getXp(), p.getLevel(),
                    XpService.nextLevelXp(p.getLevel()), points.summary(p.getId()),
                    participants.findByProfileId(p.getId()).size(), p.getCreatedAt());
        }).toList();
        List<CrewInfo> crewRows = all.stream()
                .flatMap(p -> crewMembers.findByProfileIdOrderByCreatedAtAscIdAsc(p.getId()).stream())
                .flatMap(m -> crews.findById(m.getCrewId()).stream().map(c -> new CrewInfo(c.getId(), c.getName(),
                        m.getProfileId(), nick.get(m.getProfileId()), m.getProfileId().equals(c.getOwnerProfileId()),
                        (int) crewMembers.countByCrewId(c.getId()))))
                .toList();
        List<LedgerRow> ledgerRows = all.stream()
                .flatMap(p -> ledger.findByProfileIdOrderByCreatedAtDesc(p.getId()).stream())
                .sorted(java.util.Comparator.comparing(PointsLedgerEntry::getCreatedAt).reversed())
                .map(e -> new LedgerRow(e.getId(), e.getProfileId(), nick.get(e.getProfileId()), e.getDelta(),
                        e.getReason().name().toLowerCase(Locale.ROOT), e.getChallengeId(), title.apply(e.getChallengeId()),
                        e.getRedemptionId(), e.getNote(), e.getCreatedBy(), e.getCreatedAt(), userName(e.getCreatedBy())))
                .toList();
        Instant now = Instant.now();
        List<ProgressRow> progressRows = all.stream()
                .flatMap(pr -> progress.findByProfileIdOrderByCreatedAtDesc(pr.getId()).stream())
                .map(p -> {
                    Challenge c = challenges.findById(p.getChallengeId()).orElse(null);
                    String status = c == null ? p.getStatus().name().toLowerCase(Locale.ROOT)
                            : ChallengeService.toDto(c, p.getProfileId(), p, now).status();
                    return new ProgressRow(p.getProfileId(), nick.get(p.getProfileId()), p.getChallengeId(),
                            c == null ? null : c.getTitle(), status,
                            p.getCurrent(), p.getTarget(), p.getCompletedDays(), p.getCompletedAt(),
                            c == null ? null : c.getType().name().toLowerCase(Locale.ROOT),
                            c == null ? null : c.getGoalKind().name().toLowerCase(Locale.ROOT),
                            c == null ? null : c.getDailyTarget(), c == null ? null : c.getRequiredDays());
                })
                .toList();
        List<cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminWorkoutRow> workoutRows = adminWorkouts.rows(
                workouts.findByFamilyIdOrderByStartedAtDesc(id, PageRequest.of(0, 50)).getContent());
        List<SubscriptionEventRow> eventRows = subscriptionEvents.findTop10ByFamilyIdOrderByReceivedAtDesc(id).stream()
                .map(e -> new SubscriptionEventRow(e.getId(), e.getType(), e.getProductId(), e.getStore(),
                        e.getEnvironment(), e.getExpiresAt(), e.getReceivedAt()))
                .toList();
        return new FamilyDetail(f.getId(), f.getCreatedAt(), f.isLeaderboardOptIn(), f.getPublicNickname(),
                parentRows, profileRows, crewRows, ledger.familyBalance(id), ledgerRows, progressRows, workoutRows,
                subscriptionInfo(f, now), eventRows);
    }

    /**
     * Grants free access through {@code until} (inclusive, end of that Prague day) or revokes it ({@code null}).
     * Store subscriptions are untouched. Audited without the note.
     */
    @Transactional
    public SubscriptionInfo setPremium(String familyId, LocalDate until, String rawNote) {
        AppFamily f = families.lockById(familyId).orElseThrow(() -> ApiException.notFound("Rodina nenalezena"));
        Instant now = Instant.now();
        String note = rawNote == null ? "" : rawNote.trim();
        if (until == null) {
            f.setPremiumManualUntil(null);
            f.setPremiumManualNote(null);
        } else {
            LocalDate today = FamilyTime.today(now);
            if (until.isBefore(today) || until.isAfter(today.plusYears(MAX_PREMIUM_YEARS))) {
                throw ApiException.badRequest("INVALID_DATE",
                        "Vyber datum od dneška do " + MAX_PREMIUM_YEARS + " let dopředu");
            }
            if (note.length() > MAX_PREMIUM_NOTE) {
                throw ApiException.badRequest("INVALID_NOTE", "Poznámka může mít nejvýš " + MAX_PREMIUM_NOTE + " znaků");
            }
            f.setPremiumManualUntil(FamilyTime.startOf(until.plusDays(1)).minusSeconds(1));
            f.setPremiumManualNote(note.isEmpty() ? null : note);
        }
        families.save(f);
        audit.record(until == null ? "familyapp.premium.revoke" : "familyapp.premium.grant", "AppFamily", familyId,
                until == null ? null : "{\"until\":\"" + until + "\"}");
        return subscriptionInfo(f, now);
    }

    private SubscriptionInfo subscriptionInfo(AppFamily f, Instant now) {
        SubscriptionDto s = premium.status(f, now);
        return new SubscriptionInfo(s.active(), s.required(), s.until(), s.source(),
                f.getPremiumStoreUntil(), f.getPremiumManualUntil(), f.getPremiumManualNote());
    }

    /** Manual correction of a profile's points as an {@code admin_adjustment} row; the balance can't go below zero. */
    @Transactional
    public LedgerRow adjust(String familyId, String profileId, Integer delta, String rawNote) {
        families.lockById(familyId).orElseThrow(() -> ApiException.notFound("Rodina nenalezena"));
        AppProfile profile = profileId == null ? null : profiles.findByIdAndFamilyId(profileId, familyId).orElse(null);
        if (profile == null) {
            throw ApiException.badRequest("INVALID_PROFILE", "Vyber profil, kterému se body upraví");
        }
        if (delta == null || delta == 0 || Math.abs(delta) > MAX_ADJUST) {
            throw ApiException.badRequest("INVALID_DELTA", "Zadej počet bodů (nenulový, max " + MAX_ADJUST + ")");
        }
        String note = rawNote == null ? "" : rawNote.trim();
        if (note.isEmpty() || note.length() > 500) {
            throw ApiException.badRequest("MISSING_NOTE", "Napiš důvod úpravy (max 500 znaků)");
        }
        if (points.balance(profile.getId()) + delta < 0) {
            throw ApiException.badRequest("NEGATIVE_BALANCE", "Zůstatek by klesl pod nulu");
        }
        PointsLedgerEntry e = points.adjust(profile.getId(), delta, note, SecurityUtils.currentUserId());
        audit.record("familyapp.points.adjust", "AppFamily", familyId,
                "{\"profileId\":\"" + profile.getId() + "\",\"delta\":" + delta + ",\"ledgerId\":\"" + e.getId() + "\"}");
        return new LedgerRow(e.getId(), profile.getId(), profile.getNickname(), e.getDelta(),
                e.getReason().name().toLowerCase(Locale.ROOT), null, null, null, e.getNote(), e.getCreatedBy(),
                e.getCreatedAt(), userName(e.getCreatedBy()));
    }

    @Transactional
    public void delete(String familyId) {
        families.lockById(familyId).orElseThrow(() -> ApiException.notFound("Rodina nenalezena"));
        deletion.deleteFamily(familyId);
        audit.record("familyapp.family.delete", "AppFamily", familyId);
    }

    private String userName(String userId) {
        return userId == null ? null : users.findById(userId).map(User::getName).orElse(null);
    }

    private List<String> emails(String familyId) {
        return parents.findByFamilyIdOrderByCreatedAtAsc(familyId).stream().map(AppParent::getEmail).toList();
    }

    private AppFamily family(String id) {
        return families.findById(id).orElseThrow(() -> ApiException.notFound("Rodina nenalezena"));
    }
}
