package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.core.repository.LocationRepository;
import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.KindergartenClass;
import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeRepository;
import cz.hopik4kids.cms.familyapp.repository.KindergartenClassRepository;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.ChildRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.FamilyDetail;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.FamilyRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.LedgerRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.ParentRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.ProgressRow;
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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Admin "Rodiny" (docs/family-app.md §6): search, detail, points adjustment, deletion. */
@Service
public class AdminFamilyService {

    static final int MAX_ADJUST = 100_000;

    private final AppFamilyRepository families;
    private final AppParentRepository parents;
    private final AppChildRepository children;
    private final KindergartenClassRepository classes;
    private final LocationRepository locations;
    private final ChallengeRepository challenges;
    private final ChallengeProgressRepository progress;
    private final PointsLedgerRepository ledger;
    private final PointsService points;
    private final FamilyDeletion deletion;
    private final AuditService audit;
    private final UserRepository users;

    public AdminFamilyService(AppFamilyRepository families, AppParentRepository parents, AppChildRepository children,
                              KindergartenClassRepository classes, LocationRepository locations,
                              ChallengeRepository challenges, ChallengeProgressRepository progress,
                              PointsLedgerRepository ledger, PointsService points, FamilyDeletion deletion,
                              AuditService audit, UserRepository users) {
        this.families = families;
        this.parents = parents;
        this.children = children;
        this.classes = classes;
        this.locations = locations;
        this.challenges = challenges;
        this.progress = progress;
        this.ledger = ledger;
        this.points = points;
        this.deletion = deletion;
        this.audit = audit;
        this.users = users;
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
        List<FamilyRow> items = result.getContent().stream()
                .map(f -> new FamilyRow(f.getId(), emails(f.getId()), (int) children.countByFamilyId(f.getId()),
                        ledger.balance(f.getId()), f.getCreatedAt()))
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

        List<ParentRow> parentRows = parents.findByFamilyIdOrderByCreatedAtAsc(id).stream()
                .map(p -> new ParentRow(p.getId(), p.getEmail(), p.getCreatedAt(), p.getLastSeenAt())).toList();
        List<ChildRow> childRows = children.findByFamilyIdOrderByCreatedAtAsc(id).stream().map(c -> {
            KindergartenClass cls = classes.findById(c.getClassId()).orElse(null);
            Location kg = cls == null ? null : locations.findById(cls.getLocationId()).orElse(null);
            return new ChildRow(c.getId(), c.getNickname(), c.getAvatar(), c.getClassId(),
                    cls == null ? null : cls.getName(), kg == null ? null : kg.getId(), kg == null ? null : kg.getName());
        }).toList();
        List<LedgerRow> ledgerRows = ledger.findByFamilyIdOrderByCreatedAtDesc(id).stream()
                .map(e -> new LedgerRow(e.getId(), e.getDelta(), e.getReason().name().toLowerCase(Locale.ROOT),
                        e.getChallengeId(), title.apply(e.getChallengeId()), e.getRedemptionId(), e.getNote(),
                        e.getCreatedBy(), e.getCreatedAt(), userName(e.getCreatedBy())))
                .toList();
        Instant now = Instant.now();
        List<ProgressRow> progressRows = progress.findByFamilyIdOrderByCreatedAtDesc(id).stream()
                .map(p -> {
                    Challenge c = challenges.findById(p.getChallengeId()).orElse(null);
                    String status = c == null ? p.getStatus().name().toLowerCase(Locale.ROOT)
                            : ChallengeService.toDto(c, id, p, now).status();
                    return new ProgressRow(p.getChallengeId(), c == null ? null : c.getTitle(), status,
                            p.getCurrent(), p.getTarget(), p.getCompletedDays(), p.getCompletedAt(),
                            c == null ? null : c.getType().name().toLowerCase(Locale.ROOT),
                            c == null ? null : c.getGoalKind().name().toLowerCase(Locale.ROOT),
                            c == null ? null : c.getDailyTarget(), c == null ? null : c.getRequiredDays());
                })
                .toList();
        return new FamilyDetail(f.getId(), f.getCreatedAt(), f.isLeaderboardOptIn(), f.getPublicNickname(),
                parentRows, childRows, points.summary(id), ledgerRows, progressRows);
    }

    /** Manual correction as an {@code admin_adjustment} ledger row; the balance can't go below zero. */
    @Transactional
    public LedgerRow adjust(String familyId, Integer delta, String rawNote) {
        families.lockById(familyId).orElseThrow(() -> ApiException.notFound("Rodina nenalezena"));
        if (delta == null || delta == 0 || Math.abs(delta) > MAX_ADJUST) {
            throw ApiException.badRequest("INVALID_DELTA", "Zadej počet bodů (nenulový, max " + MAX_ADJUST + ")");
        }
        String note = rawNote == null ? "" : rawNote.trim();
        if (note.isEmpty() || note.length() > 500) {
            throw ApiException.badRequest("MISSING_NOTE", "Napiš důvod úpravy (max 500 znaků)");
        }
        if (points.balance(familyId) + delta < 0) {
            throw ApiException.badRequest("NEGATIVE_BALANCE", "Zůstatek by klesl pod nulu");
        }
        PointsLedgerEntry e = points.adjust(familyId, delta, note, SecurityUtils.currentUserId());
        audit.record("familyapp.points.adjust", "AppFamily", familyId,
                "{\"delta\":" + delta + ",\"ledgerId\":\"" + e.getId() + "\"}");
        return new LedgerRow(e.getId(), e.getDelta(), e.getReason().name().toLowerCase(Locale.ROOT), null, null,
                null, e.getNote(), e.getCreatedBy(), e.getCreatedAt(), userName(e.getCreatedBy()));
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
