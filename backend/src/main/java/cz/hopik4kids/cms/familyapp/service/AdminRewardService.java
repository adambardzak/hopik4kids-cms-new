package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.Reward;
import cz.hopik4kids.cms.familyapp.domain.RewardCode;
import cz.hopik4kids.cms.familyapp.domain.RewardStatus;
import cz.hopik4kids.cms.familyapp.domain.RewardType;
import cz.hopik4kids.cms.familyapp.domain.Sponsor;
import cz.hopik4kids.cms.familyapp.repository.ChallengeRepository;
import cz.hopik4kids.cms.familyapp.repository.RedemptionRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardCodeRepository;
import cz.hopik4kids.cms.familyapp.repository.RewardRepository;
import cz.hopik4kids.cms.familyapp.repository.SponsorRepository;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.AdminRewardDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.AdminSponsorDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.CodesImportResult;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.RewardRequest;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.SponsorRequest;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.EnumParser;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Admin "Odměny" and "Sponzoři" (docs/family-app.md §6). Owner/admin; every write audited. */
@Service
public class AdminRewardService {

    static final int MAX_CODE_LENGTH = 100;
    static final int MAX_CODES_PER_IMPORT = 20_000;
    private static final Pattern URL = Pattern.compile("^https?://\\S+$");
    private static final Set<String> CSV_HEADERS = Set.of("code", "codes", "kod", "kód", "kody", "kódy");

    private final SponsorRepository sponsors;
    private final RewardRepository rewards;
    private final RewardCodeRepository codes;
    private final RedemptionRepository redemptions;
    private final ChallengeRepository challenges;
    private final MediaUrls mediaUrls;
    private final AuditService audit;

    public AdminRewardService(SponsorRepository sponsors, RewardRepository rewards, RewardCodeRepository codes,
                              RedemptionRepository redemptions, ChallengeRepository challenges, MediaUrls mediaUrls,
                              AuditService audit) {
        this.sponsors = sponsors;
        this.rewards = rewards;
        this.codes = codes;
        this.redemptions = redemptions;
        this.challenges = challenges;
        this.mediaUrls = mediaUrls;
        this.audit = audit;
    }

    // --- sponsors -------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<AdminSponsorDto> sponsors() {
        return sponsors.findAllByOrderByNameAsc().stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public AdminSponsorDto sponsor(String id) {
        return toDto(findSponsor(id));
    }

    @Transactional
    public AdminSponsorDto saveSponsor(String id, SponsorRequest req) {
        Sponsor s = id == null ? new Sponsor() : findSponsor(id);
        String name = req == null || req.name() == null ? "" : req.name().trim();
        if (name.isEmpty() || name.length() > 200) {
            throw ApiException.badRequest("MISSING_NAME", "Název sponzora je povinný (max 200 znaků)");
        }
        String web = blankToNull(req.websiteUrl());
        if (web != null && (web.length() > 500 || !URL.matcher(web).matches())) {
            throw ApiException.badRequest("INVALID_URL", "Web musí začínat http:// nebo https://");
        }
        String logo = blankToNull(req.logoMediaId());
        if (logo != null && !mediaUrls.exists(logo)) {
            throw ApiException.badRequest("INVALID_MEDIA", "Logo nenalezeno, nahraj ho prosím znovu");
        }
        s.setName(name);
        s.setWebsiteUrl(web);
        s.setLogoMediaId(logo);
        s = sponsors.save(s);
        audit.record(id == null ? "familyapp.sponsor.create" : "familyapp.sponsor.update", "Sponsor", s.getId());
        return toDto(s);
    }

    @Transactional
    public void deleteSponsor(String id) {
        Sponsor s = findSponsor(id);
        if (rewards.existsBySponsorId(id) || challenges.existsBySponsorId(id)) {
            throw ApiException.conflict("SPONSOR_IN_USE", "Sponzor má odměny nebo výzvy, nejdřív je odeber");
        }
        sponsors.delete(s);
        audit.record("familyapp.sponsor.delete", "Sponsor", id);
    }

    // --- rewards --------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<AdminRewardDto> rewards(String status) {
        List<Reward> rows = status == null || status.isBlank() ? rewards.findAllByOrderByCreatedAtDesc()
                : rewards.findByStatusOrderByCreatedAtDesc(EnumParser.parse(RewardStatus.class, status, "status"));
        return rows.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public AdminRewardDto reward(String id) {
        return toDto(findReward(id));
    }

    /** Create, or update in any status (stock top-ups, archiving); the reward row is locked against redeems. */
    @Transactional
    public AdminRewardDto saveReward(String id, RewardRequest req) {
        if (req == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        Reward r = id == null ? new Reward()
                : rewards.lockById(id).orElseThrow(() -> ApiException.notFound("Odměna nenalezena"));
        RewardType type = EnumParser.parseRequired(RewardType.class, req.type(), "type");
        if (id != null && type != r.getType() && redemptions.countByRewardId(id) > 0) {
            throw ApiException.conflict("REWARD_TYPE_LOCKED", "Typ odměny už nejde změnit, někdo ji vyměnil");
        }
        String title = req.title() == null ? "" : req.title().trim();
        if (title.isEmpty() || title.length() > 200) {
            throw ApiException.badRequest("MISSING_TITLE", "Název odměny je povinný (max 200 znaků)");
        }
        String description = req.description() == null ? "" : req.description().trim();
        if (description.length() > 2000) {
            throw ApiException.badRequest("INVALID_DESCRIPTION", "Popis může mít nejvýš 2000 znaků");
        }
        if (req.pricePoints() == null || req.pricePoints() < 1 || req.pricePoints() > 1_000_000) {
            throw ApiException.badRequest("INVALID_PRICE", "Cena musí být 1 až 1 000 000 bodů");
        }
        if (req.stockLeft() != null && (req.stockLeft() < 0 || req.stockLeft() > 1_000_000)) {
            throw ApiException.badRequest("INVALID_STOCK", "Sklad musí být 0 až 1 000 000, nebo prázdný pro neomezeně");
        }
        Integer pickupDays = type == RewardType.PHYSICAL ? req.pickupDays() : null;
        if (pickupDays != null && (pickupDays < 1 || pickupDays > 365)) {
            throw ApiException.badRequest("INVALID_PICKUP_DAYS", "Lhůta na vyzvednutí musí být 1 až 365 dní");
        }
        String sponsorId = blankToNull(req.sponsorId());
        if (sponsorId != null && !sponsors.existsById(sponsorId)) {
            throw ApiException.badRequest("INVALID_SPONSOR", "Sponzor nenalezen");
        }
        String image = blankToNull(req.imageMediaId());
        if (image != null && !mediaUrls.exists(image)) {
            throw ApiException.badRequest("INVALID_MEDIA", "Obrázek nenalezen, nahraj ho prosím znovu");
        }
        RewardStatus status = req.status() == null || req.status().isBlank()
                ? (id == null ? RewardStatus.DRAFT : r.getStatus())
                : EnumParser.parse(RewardStatus.class, req.status(), "status");

        r.setType(type);
        r.setTitle(title);
        r.setDescription(description);
        r.setPricePoints(req.pricePoints());
        r.setStockLeft(req.stockLeft());
        r.setAvailableUntil(req.availableUntil());
        r.setPickupDays(pickupDays);
        r.setSponsorId(sponsorId);
        r.setImageMediaId(image);
        r.setStatus(status);
        r = rewards.save(r);
        audit.record(id == null ? "familyapp.reward.create" : "familyapp.reward.update", "Reward", r.getId(),
                "{\"status\":\"" + status.name() + "\"}");
        return toDto(r);
    }

    /** Only never-redeemed rewards can be deleted (codes go with them); otherwise archive. */
    @Transactional
    public void deleteReward(String id) {
        Reward r = findReward(id);
        if (redemptions.countByRewardId(id) > 0) {
            throw ApiException.conflict("REWARD_IN_USE", "Odměnu už někdo vyměnil, můžeš ji jen archivovat");
        }
        rewards.delete(r);
        audit.record("familyapp.reward.delete", "Reward", id);
    }

    /** Adds codes to a code reward; trims, drops a header line, dedupes against the upload and the DB. */
    @Transactional
    public CodesImportResult importCodes(String rewardId, List<String> raw) {
        Reward r = rewards.lockById(rewardId).orElseThrow(() -> ApiException.notFound("Odměna nenalezena"));
        if (r.getType() != RewardType.CODE) {
            throw ApiException.conflict("NOT_CODE_REWARD", "Kódy jde nahrát jen k odměně typu slevový kód");
        }
        if (raw == null || raw.isEmpty()) {
            throw ApiException.badRequest("NO_CODES", "Soubor neobsahuje žádné kódy");
        }
        if (raw.size() > MAX_CODES_PER_IMPORT) {
            throw ApiException.badRequest("TOO_MANY_CODES", "Najednou jde nahrát nejvýš " + MAX_CODES_PER_IMPORT + " kódů");
        }
        int invalid = 0;
        int duplicates = 0;
        Set<String> unique = new LinkedHashSet<>();
        for (String s : raw) {
            String code = s == null ? "" : s.trim();
            if (code.isEmpty() || code.length() > MAX_CODE_LENGTH || code.chars().anyMatch(Character::isWhitespace)) {
                invalid++;
            } else if (!unique.add(code)) {
                duplicates++;
            }
        }
        List<String> existing = new ArrayList<>();
        List<String> batch = new ArrayList<>(unique);
        for (int i = 0; i < batch.size(); i += 1000) {
            codes.findByRewardIdAndCodeIn(rewardId, batch.subList(i, Math.min(batch.size(), i + 1000)))
                    .forEach(c -> existing.add(c.getCode()));
        }
        unique.removeAll(existing);
        duplicates += existing.size();
        List<RewardCode> rows = unique.stream().map(code -> {
            RewardCode c = new RewardCode();
            c.setRewardId(rewardId);
            c.setCode(code);
            return c;
        }).toList();
        codes.saveAll(rows);
        codes.flush();
        audit.record("familyapp.reward.codes_import", "Reward", rewardId,
                "{\"imported\":" + rows.size() + ",\"skipped\":" + duplicates + ",\"invalid\":" + invalid + "}");
        return new CodesImportResult(rows.size(), duplicates, invalid, codes.countByRewardIdAndRedemptionIdIsNull(rewardId));
    }

    /** One code per line; commas/semicolons also separate; quotes stripped; a header line is ignored. */
    public static List<String> parseCsv(String text) {
        List<String> out = new ArrayList<>();
        String[] lines = text.replace("﻿", "").split("\\r?\\n|\\r");
        for (int i = 0; i < lines.length; i++) {
            for (String cell : lines[i].split("[,;\\t]")) {
                String v = cell.trim().replaceAll("^\"|\"$", "").trim();
                if (i == 0 && CSV_HEADERS.contains(v.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                if (!v.isEmpty()) {
                    out.add(v);
                }
            }
        }
        return out;
    }

    private AdminSponsorDto toDto(Sponsor s) {
        return new AdminSponsorDto(s.getId(), s.getName(), s.getLogoMediaId(), mediaUrls.url(s.getLogoMediaId()),
                s.getWebsiteUrl(), s.getCreatedAt());
    }

    private AdminRewardDto toDto(Reward r) {
        return new AdminRewardDto(r.getId(), r.getType().name().toLowerCase(Locale.ROOT), r.getTitle(),
                r.getDescription(), r.getImageMediaId(), mediaUrls.url(r.getImageMediaId()), r.getPricePoints(),
                r.getSponsorId(), r.getStockLeft(), r.getAvailableUntil(), r.getPickupDays(),
                r.getStatus().name().toLowerCase(Locale.ROOT), r.getCreatedAt(),
                codes.countByRewardIdAndRedemptionIdIsNull(r.getId()),
                codes.countByRewardIdAndRedemptionIdIsNotNull(r.getId()),
                redemptions.countByRewardId(r.getId()));
    }

    private Sponsor findSponsor(String id) {
        return sponsors.findById(id).orElseThrow(() -> ApiException.notFound("Sponzor nenalezen"));
    }

    private Reward findReward(String id) {
        return rewards.findById(id).orElseThrow(() -> ApiException.notFound("Odměna nenalezena"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
