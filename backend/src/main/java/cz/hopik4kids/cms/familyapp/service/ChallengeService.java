package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.ActivitySource;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeProgress;
import cz.hopik4kids.cms.familyapp.domain.ChallengeStatus;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.domain.ProgressStatus;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.ChallengeDto;
import cz.hopik4kids.cms.familyapp.web.dto.ChallengeProgressDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Challenges as the app sees them: active list for a profile (by audience, docs/app-v2.md §1), detail, the
 * profile's progress, manual completion. {@code profileId} missing = v1 fallback ({@link Profiles}).
 */
@Service
public class ChallengeService {

    private final ChallengeRepository challenges;
    private final ChallengeProgressRepository progress;
    private final AppFamilyRepository families;
    private final PointsService points;
    private final XpService xp;
    private final Profiles profiles;

    public ChallengeService(ChallengeRepository challenges, ChallengeProgressRepository progress,
                            AppFamilyRepository families, PointsService points, XpService xp, Profiles profiles) {
        this.challenges = challenges;
        this.progress = progress;
        this.families = families;
        this.points = points;
        this.xp = xp;
        this.profiles = profiles;
    }

    /** Published challenges running today (Europe/Prague) for the profile's kind; all of them without a profile. */
    @Transactional(readOnly = true)
    public List<ChallengeDto> listActive(FamilyPrincipal p, String profileId) {
        AppProfile profile = profiles.find(p, profileId).orElse(null);
        return challenges.findActiveOn(FamilyTime.today(Instant.now())).stream()
                .filter(c -> profile == null || forProfile(c, profile))
                .map(ChallengeDto::from).toList();
    }

    @Transactional(readOnly = true)
    public ChallengeDto get(String id) {
        return ChallengeDto.from(visible(id));
    }

    /** Before any data the profile is {@code in_progress} with 0 (as in the mobile mock). */
    @Transactional(readOnly = true)
    public ChallengeProgressDto progress(FamilyPrincipal p, String id, String profileId) {
        AppProfile profile = profiles.require(p, profileId);
        Challenge c = visibleFor(id, profile);
        return toDto(c, profile.getId(), progress.findByChallengeIdAndProfileId(id, profile.getId()).orElse(null),
                Instant.now());
    }

    /** Manual challenges only (409 otherwise). Idempotent: completing twice pays once. */
    @Transactional
    public ChallengeProgressDto completeManual(FamilyPrincipal p, String id, String profileId) {
        Instant now = Instant.now();
        families.lockById(p.familyId()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED", "Účet už neexistuje, přihlaste se prosím znovu"));
        AppProfile profile = profiles.require(p, profileId);
        Challenge c = visibleFor(id, profile);
        if (c.getGoalKind() != GoalKind.MANUAL) {
            throw ApiException.conflict("NOT_MANUAL", "Tuhle výzvu nejde splnit ručně, počítá se z pohybu");
        }
        ChallengeProgress row = progress.findByChallengeIdAndProfileId(id, profile.getId()).orElse(null);
        if (row != null && row.getStatus() == ProgressStatus.COMPLETED) {
            return toDto(c, profile.getId(), row, now);
        }
        boolean open = c.getStatus() == ChallengeStatus.PUBLISHED
                && !FamilyTime.today(now).isBefore(c.getStartsOn())
                && !now.isAfter(c.getSyncGraceUntil());
        if (!open || (row != null && row.getStatus() == ProgressStatus.FAILED)) {
            throw ApiException.conflict("CHALLENGE_CLOSED", "Výzva už neběží");
        }
        if (row == null) {
            row = new ChallengeProgress();
            row.setChallengeId(id);
            row.setProfileId(profile.getId());
        }
        row.setSource(ActivitySource.MANUAL);
        row.setCurrent(1);
        row.setTarget(1);
        row.setStatus(ProgressStatus.COMPLETED);
        row.setCompletedAt(now);
        row = progress.saveAndFlush(row);
        points.awardChallenge(profile.getId(), c, now);
        xp.recompute(profile.getId());
        return toDto(c, profile.getId(), row, now);
    }

    static boolean forProfile(Challenge c, AppProfile profile) {
        return c.getAudiences() != null && c.getAudiences().contains(profile.getKind());
    }

    /** Drafts don't exist for the app. */
    private Challenge visible(String id) {
        return challenges.findById(id).filter(c -> c.getStatus() != ChallengeStatus.DRAFT)
                .orElseThrow(() -> ApiException.notFound("Výzva nenalezena"));
    }

    /** A challenge for another audience doesn't exist for the profile. */
    private Challenge visibleFor(String id, AppProfile profile) {
        Challenge c = visible(id);
        if (!forProfile(c, profile)) {
            throw ApiException.notFound("Výzva nenalezena");
        }
        return c;
    }

    static ChallengeProgressDto toDto(Challenge c, String profileId, ChallengeProgress row, Instant now) {
        boolean over = now.isAfter(c.getSyncGraceUntil());
        if (row == null) {
            int target = switch (c.getGoalKind()) {
                case TOTAL -> c.getTarget();
                case DAILY -> c.getRequiredDays();
                case MANUAL -> 1;
            };
            return new ChallengeProgressDto(c.getId(), profileId, "manual", 0, target,
                    c.getGoalKind() == GoalKind.DAILY ? 0 : null, over ? "failed" : "in_progress", null);
        }
        // The nightly job may not have run yet: past the grace period, unfinished means failed.
        ProgressStatus status = row.getStatus() == ProgressStatus.IN_PROGRESS && over ? ProgressStatus.FAILED : row.getStatus();
        return new ChallengeProgressDto(c.getId(), profileId, row.getSource().name().toLowerCase(Locale.ROOT),
                row.getCurrent(), row.getTarget(), row.getCompletedDays(),
                status.name().toLowerCase(Locale.ROOT), row.getCompletedAt());
    }
}
