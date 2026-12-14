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
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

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

    public PickupService(RedemptionRepository redemptions, RewardRepository rewards, AppChildRepository children,
                         AppParentRepository parents, KindergartenClassRepository classes,
                         LocationRepository locations, MediaUrls mediaUrls, AuditService audit) {
        this.redemptions = redemptions;
        this.rewards = rewards;
        this.children = children;
        this.parents = parents;
        this.classes = classes;
        this.locations = locations;
        this.mediaUrls = mediaUrls;
        this.audit = audit;
    }

    /** Read-only lookup by the scanned token; shows the status too, so a second scan says "already handed over". */
    @Transactional(readOnly = true)
    public PickupRow scan(String token) {
        if (token == null || token.isBlank()) {
            throw ApiException.badRequest("MISSING_TOKEN", "Naskenuj QR kód z aplikace");
        }
        Redemption r = redemptions.findByPickupTokenHash(TokenGenerator.hash(token.trim()))
                .orElseThrow(() -> ApiException.notFound("Tenhle QR kód neznáme"));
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

    /** Newest 500 with the status (default pending pickup), optionally only families with a child in the kindergarten. */
    @Transactional(readOnly = true)
    public List<PickupRow> list(String status, String kindergartenId) {
        RedemptionStatus st = status == null || status.isBlank() ? RedemptionStatus.PENDING_PICKUP
                : EnumParser.parse(RedemptionStatus.class, status, "status");
        boolean filter = kindergartenId != null && !kindergartenId.isBlank();
        return redemptions.findTop500ByStatusOrderByCreatedAtDesc(st).stream()
                .filter(r -> !filter || familyKindergartens(r.getFamilyId()).contains(kindergartenId))
                .map(this::toRow)
                .toList();
    }

    private Set<String> familyKindergartens(String familyId) {
        if (familyId == null) {
            return Set.of();
        }
        return children.findByFamilyIdOrderByCreatedAtAsc(familyId).stream()
                .map(c -> classes.findById(c.getClassId()).map(KindergartenClass::getLocationId).orElse(null))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private PickupRow toRow(Redemption r) {
        Reward reward = rewards.findById(r.getRewardId()).orElse(null);
        List<ChildInfo> kids = r.getFamilyId() == null ? List.of()
                : children.findByFamilyIdOrderByCreatedAtAsc(r.getFamilyId()).stream().map(c -> {
                    KindergartenClass cls = classes.findById(c.getClassId()).orElse(null);
                    Location kg = cls == null ? null : locations.findById(cls.getLocationId()).orElse(null);
                    return new ChildInfo(c.getNickname(), cls == null ? null : cls.getName(),
                            kg == null ? null : kg.getName());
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
