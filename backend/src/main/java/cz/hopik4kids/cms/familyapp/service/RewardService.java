package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.PointsLedgerEntry;
import cz.hopik4kids.cms.familyapp.domain.PointsReason;
import cz.hopik4kids.cms.familyapp.domain.Redemption;
import cz.hopik4kids.cms.familyapp.domain.RedemptionStatus;
import cz.hopik4kids.cms.familyapp.domain.Reward;
import cz.hopik4kids.cms.familyapp.domain.RewardCode;
import cz.hopik4kids.cms.familyapp.domain.RewardStatus;
import cz.hopik4kids.cms.familyapp.domain.RewardType;
import cz.hopik4kids.cms.familyapp.domain.Sponsor;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.PointsLedgerRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardCodeRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import cz.hopik4kids.cms.familyapp.repository.SponsorRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.RedemptionDto;
import cz.hopik4kids.cms.familyapp.web.dto.RewardDto;
import cz.hopik4kids.cms.familyapp.web.dto.SponsorDto;
import cz.hopik4kids.cms.kernel.crypto.TokenGenerator;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/** Rewards as the app sees them, and redeeming (docs/family-app.md §4.4). */
@Service
public class RewardService {

    private final RewardRepository rewards;
    private final RewardCodeRepository codes;
    private final RedemptionRepository redemptions;
    private final SponsorRepository sponsors;
    private final PointsLedgerRepository ledger;
    private final AppFamilyRepository families;
    private final MediaUrls mediaUrls;
    private final Profiles profiles;
    private final int defaultPickupDays;

    public RewardService(RewardRepository rewards, RewardCodeRepository codes, RedemptionRepository redemptions,
                         SponsorRepository sponsors, PointsLedgerRepository ledger, AppFamilyRepository families,
                         MediaUrls mediaUrls, Profiles profiles, @Value("${app.family.pickup-days:14}") int defaultPickupDays) {
        this.rewards = rewards;
        this.codes = codes;
        this.redemptions = redemptions;
        this.sponsors = sponsors;
        this.ledger = ledger;
        this.families = families;
        this.mediaUrls = mediaUrls;
        this.profiles = profiles;
        this.defaultPickupDays = defaultPickupDays;
    }

    @Transactional(readOnly = true)
    public List<RewardDto> list() {
        return rewards.findAvailable(Instant.now()).stream().map(this::toDto).toList();
    }

    /** Also archived/expired rewards, so "Moje odměny" can show what was redeemed; drafts are 404. */
    @Transactional(readOnly = true)
    public RewardDto get(String id) {
        return rewards.findById(id).filter(r -> r.getStatus() != RewardStatus.DRAFT).map(this::toDto)
                .orElseThrow(() -> ApiException.notFound("Odměna nenalezena"));
    }

    @Transactional(readOnly = true)
    public SponsorDto sponsor(String id) {
        Sponsor s = sponsors.findById(id).orElseThrow(() -> ApiException.notFound("Sponzor nenalezen"));
        return new SponsorDto(s.getId(), s.getName(), mediaUrls.url(s.getLogoMediaId()), s.getWebsiteUrl());
    }

    @Transactional(readOnly = true)
    public List<RedemptionDto> redemptions(FamilyPrincipal p, String profileId) {
        return profiles.find(p, profileId)
                .map(x -> redemptions.findByProfileIdOrderByCreatedAtDesc(x.getId()).stream().map(RewardService::toDto).toList())
                .orElse(List.of());
    }

    /**
     * One transaction: household lock (the profile's balance), then reward lock (stock, codes). All checks run before any
     * write, so a refusal changes nothing. Lock order family → reward everywhere, so no deadlocks.
     */
    @Transactional
    public RedemptionDto redeem(FamilyPrincipal p, String rewardId, String profileId) {
        Instant now = Instant.now();
        families.lockById(p.familyId()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED", "Účet už neexistuje, přihlaste se prosím znovu"));
        String payer = profiles.require(p, profileId).getId();
        Reward r = rewards.lockById(rewardId).filter(x -> x.getStatus() != RewardStatus.DRAFT)
                .orElseThrow(() -> ApiException.notFound("Odměna nenalezena"));

        if (r.getStatus() != RewardStatus.PUBLISHED || (r.getAvailableUntil() != null && !now.isBefore(r.getAvailableUntil()))) {
            throw ApiException.conflict("REWARD_UNAVAILABLE", "Tahle odměna už není k dispozici");
        }
        if (r.getStockLeft() != null && r.getStockLeft() <= 0) {
            throw ApiException.conflict("OUT_OF_STOCK", "Odměna je vyprodaná");
        }
        if (ledger.balance(payer) < r.getPricePoints()) {
            throw ApiException.conflict("INSUFFICIENT_POINTS", "Na tuhle odměnu zatím nemáte dost bodů");
        }
        RewardCode code = null;
        if (r.getType() == RewardType.CODE) {
            code = codes.findFirstByRewardIdAndRedemptionIdIsNullOrderByCreatedAtAsc(r.getId())
                    .orElseThrow(() -> ApiException.conflict("NO_CODES_LEFT", "Slevové kódy už došly, zkuste to prosím později"));
        }

        Redemption red = new Redemption();
        red.setRewardId(r.getId());
        red.setFamilyId(p.familyId());
        red.setProfileId(payer);
        red.setPointsSpent(r.getPricePoints());
        String rawToken = null;
        if (code != null) {
            red.setStatus(RedemptionStatus.CODE_ISSUED);
            red.setCode(code.getCode());
        } else {
            red.setStatus(RedemptionStatus.PENDING_PICKUP);
            rawToken = TokenGenerator.randomToken(); // 256 bits, URL-safe
            red.setPickupTokenHash(TokenGenerator.hash(rawToken));
            red.setPickupToken(rawToken);
            assignPickupCode(red, redemptions);
            int days = r.getPickupDays() != null ? r.getPickupDays() : defaultPickupDays;
            red.setPickupDeadline(now.plus(Duration.ofDays(days)));
        }
        red = redemptions.saveAndFlush(red);

        if (code != null) {
            code.setRedemptionId(red.getId());
            codes.save(code);
        }
        if (r.getStockLeft() != null) {
            r.setStockLeft(r.getStockLeft() - 1);
            rewards.save(r);
        }
        PointsLedgerEntry e = new PointsLedgerEntry();
        e.setProfileId(payer);
        e.setDelta(-r.getPricePoints());
        e.setReason(PointsReason.REDEMPTION);
        e.setRedemptionId(red.getId());
        ledger.save(e);
        return toDto(red);
    }

    /** Fresh short code, unique among pending pickups (retries on the rare collision; DB index is the backstop). */
    public static void assignPickupCode(Redemption red, RedemptionRepository redemptions) {
        for (int attempt = 0; attempt < 10; attempt++) {
            String code = PickupCodes.generate();
            String hash = PickupCodes.hash(code);
            if (!redemptions.existsByPickupCodeHashAndStatus(hash, RedemptionStatus.PENDING_PICKUP)) {
                red.setPickupCode(code);
                red.setPickupCodeHash(hash);
                return;
            }
        }
        throw new IllegalStateException("Could not generate a unique pickup code");
    }

    RewardDto toDto(Reward r) {
        return new RewardDto(r.getId(), r.getType().name().toLowerCase(Locale.ROOT), r.getTitle(), r.getDescription(),
                mediaUrls.url(r.getImageMediaId()), r.getPricePoints(), r.getSponsorId(), effectiveStock(r),
                r.getAvailableUntil());
    }

    /** For code rewards the free codes cap the stock, so the app shows "sold out" when codes run out. */
    Integer effectiveStock(Reward r) {
        if (r.getType() != RewardType.CODE) {
            return r.getStockLeft();
        }
        int free = (int) codes.countByRewardIdAndRedemptionIdIsNull(r.getId());
        return r.getStockLeft() == null ? free : Math.min(r.getStockLeft(), free);
    }

    static RedemptionDto toDto(Redemption r) {
        boolean pending = r.getStatus() == RedemptionStatus.PENDING_PICKUP;
        return new RedemptionDto(r.getId(), r.getRewardId(), r.getFamilyId(), r.getProfileId(), r.getStatus().name().toLowerCase(Locale.ROOT),
                r.getPointsSpent(), r.getCreatedAt(), r.getCode(), pending ? r.getPickupToken() : null,
                r.getPickupDeadline(), pending ? PickupCodes.display(r.getPickupCode()) : null);
    }
}
