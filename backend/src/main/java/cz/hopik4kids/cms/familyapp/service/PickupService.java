package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.core.repository.LocationRepository;
import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.KindergartenClass;
import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.domain.Reward;
import cz.hopik4kids.cms.familyapp.repository.AppChildRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.KindergartenClassRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import cz.hopik4kids.cms.familyapp.web.dto.PickupDtos.ChildInfo;
import cz.hopik4kids.cms.familyapp.web.dto.PickupDtos.PickupRow;
import cz.hopik4kids.cms.kernel.crypto.TokenGenerator;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.EnumParser;
import cz.hopik4kids.cms.kernel.web.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/** Handing over physical rewards: scan the QR from the app, confirm, list pending pickups. */
@Service
public class PickupService {

    private final RedemptionRepository redemptions;
    private final RewardRepository rewards;
    private final AppChildRepository children;
    private final AppParentRepository parents;
    private final KindergartenClassRepository classes;
    private final LocationRepository locations;
    private final MediaUrls mediaUrls;
    private final AuditService audit;
    private final PickupScanLimiter scanLimiter;

    public PickupService(RedemptionRepository redemptions, RewardRepository rewards, AppChildRepository children,
                         AppParentRepository parents, KindergartenClassRepository classes,
                         LocationRepository locations, MediaUrls mediaUrls, AuditService audit,
                         PickupScanLimiter scanLimiter) {
        this.redemptions = redemptions;
        this.rewards = rewards;
        this.children = children;
        this.parents = parents;
        this.classes = classes;
        this.locations = locations;
        this.mediaUrls = mediaUrls;
        this.audit = audit;
        this.scanLimiter = scanLimiter;
    }

    /**
     * Lookup by the scanned QR token or the typed short code; shows the status too, so a second scan says
     * "already handed over". Rate-limited per admin user; failed code lookups are audited.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public PickupRow scan(String token, String code) {
        scanLimiter.check(SecurityUtils.currentUserId());
        if (token != null && !token.isBlank()) {
            Redemption r = redemptions.findByPickupTokenHash(TokenGenerator.hash(token.trim()))
                    .orElseThrow(() -> ApiException.notFound("Tenhle QR kód neznáme"));
            return toRow(r);
        }
        if (code == null || code.isBlank()) {
            throw ApiException.badRequest("MISSING_TOKEN", "Naskenuj QR kód nebo opiš kód z aplikace");
        }
        String normalized = PickupCodes.normalize(code);
        Redemption r = normalized == null ? null : redemptions
                .findByPickupCodeHashAndStatus(PickupCodes.hash(normalized), RedemptionStatus.PENDING_PICKUP).orElse(null);
        if (r == null) {
            audit.record("familyapp.pickup.code_not_found", "Redemption", null);
            throw ApiException.notFound("Tenhle kód neznáme, nebo už odměna byla vydaná");
        }
        return toRow(r);
    }

    @Transactional
    public PickupRow handOver(String redemptionId) {
        Redemption r = redemptions.lockById(redemptionId)
                .orElseThrow(() -> ApiException.notFound("Výdej nenalezen"));
        if (r.getStatus() != RedemptionStatus.PENDING_PICKUP) {
            throw ApiException.conflict("NOT_PENDING", switch (r.getStatus()) {
                case HANDED_OVER -> "Odměna už byla vydána";
                case EXPIRED -> "Lhůta na vyzvednutí propadla, body se vrátily";
                default -> "Tuhle odměnu nejde vydat";
            });
        }
        if (r.getPickupDeadline() != null && r.getPickupDeadline().isBefore(Instant.now())) {
            throw ApiException.conflict("PICKUP_EXPIRED", "Lhůta na vyzvednutí už propadla");
        }
        r.setStatus(RedemptionStatus.HANDED_OVER);
        r.setHandedOverBy(SecurityUtils.currentUserId());
        r.setHandedOverAt(Instant.now());
        r = redemptions.save(r);
        audit.record("familyapp.redemption.hand_over", "Redemption", r.getId());
        return toRow(r);
    }

    /** Status defaults to pending pickup; optional kindergarten filter runs in SQL. {@code page} is 1-based. */
    @Transactional(readOnly = true)
    public PageResponse<PickupRow> list(String status, String kindergartenId, Integer page, Integer pageSize) {
        RedemptionStatus st = status == null || status.isBlank() ? RedemptionStatus.PENDING_PICKUP
                : EnumParser.parse(RedemptionStatus.class, status, "status");
        int size = pageSize == null ? 50 : Math.max(1, Math.min(200, pageSize));
        int pg = page == null ? 1 : Math.max(1, page);
        PageRequest req = PageRequest.of(pg - 1, size);
        Page<Redemption> result = kindergartenId == null || kindergartenId.isBlank()
                ? redemptions.findByStatusOrderByCreatedAtDesc(st, req)
                : redemptions.findByStatusAndKindergarten(st, kindergartenId, req);
        return new PageResponse<>(result.getContent().stream().map(this::toRow).toList(),
                result.getTotalElements(), pg, size);
    }

    private PickupRow toRow(Redemption r) {
        Reward reward = rewards.findById(r.getRewardId()).orElse(null);
        List<ChildInfo> kids = r.getFamilyId() == null ? List.of()
                : children.findByFamilyIdOrderByCreatedAtAsc(r.getFamilyId()).stream().map(c -> {
                    KindergartenClass cls = classes.findById(c.getClassId()).orElse(null);
                    Location kg = cls == null ? null : locations.findById(cls.getLocationId()).orElse(null);
                    return new ChildInfo(c.getNickname(), cls == null ? null : cls.getName(),
                            kg == null ? null : kg.getName(), kg == null ? null : kg.getId(), c.getClassId());
                }).toList();
        // Trainers hand over by child nickname and class; e-mails only for owner/admin.
        List<String> emails = !SecurityUtils.isPrivileged() || r.getFamilyId() == null ? null
                : parents.findByFamilyIdOrderByCreatedAtAsc(r.getFamilyId()).stream().map(AppParent::getEmail).toList();
        return new PickupRow(r.getId(), r.getRewardId(), reward == null ? null : reward.getTitle(),
                reward == null ? null : reward.getType().name().toLowerCase(Locale.ROOT),
                reward == null ? null : mediaUrls.url(reward.getImageMediaId()),
                r.getStatus().name().toLowerCase(Locale.ROOT), r.getPointsSpent(), r.getCreatedAt(),
                r.getPickupDeadline(), r.getHandedOverAt(), kids, emails);
    }
}
