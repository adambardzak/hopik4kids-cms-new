package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.ActivitySource;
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

/** Challenges as the app sees them: active list, detail, the family's progress, manual completion. */
@Service
public class ChallengeService {

    private final ChallengeRepository challenges;
    private final ChallengeProgressRepository progress;
    private final AppFamilyRepository families;
    private final PointsService points;

    public ChallengeService(ChallengeRepository challenges, ChallengeProgressRepository progress,
                            AppFamilyRepository families, PointsService points) {
        this.challenges = challenges;
        this.progress = progress;
        this.families = families;
        this.points = points;
    }

    /** Published challenges running today (Europe/Prague). */
    @Transactional(readOnly = true)
    public List<ChallengeDto> listActive() {
        return challenges.findActiveOn(FamilyTime.today(Instant.now())).stream().map(ChallengeDto::from).toList();
    }

    @Transactional(readOnly = true)
    public ChallengeDto get(String id) {
        return ChallengeDto.from(visible(id));
    }

    /** Before any data the family is {@code in_progress} with 0 (as in the mobile mock). */
    @Transactional(readOnly = true)
    public ChallengeProgressDto progress(FamilyPrincipal p, String id) {
        Challenge c = visible(id);
        return toDto(c, p.familyId(), progress.findByChallengeIdAndFamilyId(id, p.familyId()).orElse(null), Instant.now());
    }

    /** Manual challenges only (409 otherwise). Idempotent: completing twice pays once. */
    @Transactional
    public ChallengeProgressDto completeManual(FamilyPrincipal p, String id) {
        Instant now = Instant.now();
        families.lockById(p.familyId()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED", "Účet už neexistuje, přihlaste se prosím znovu"));
        Challenge c = visible(id);
        if (c.getGoalKind() != GoalKind.MANUAL) {
            throw ApiException.conflict("NOT_MANUAL", "Tuhle výzvu nejde splnit ručně, počítá se z pohybu");
        }
        ChallengeProgress row = progress.findByChallengeIdAndFamilyId(id, p.familyId()).orElse(null);
        if (row != null && row.getStatus() == ProgressStatus.COMPLETED) {
            return toDto(c, p.familyId(), row, now);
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
            row.setFamilyId(p.familyId());
        }
        row.setSource(ActivitySource.MANUAL);
        row.setCurrent(1);
        row.setTarget(1);
        row.setStatus(ProgressStatus.COMPLETED);
        row.setCompletedAt(now);
        row = progress.saveAndFlush(row);
        points.awardChallenge(p.familyId(), c, now);
        return toDto(c, p.familyId(), row, now);
    }

    /** Drafts don't exist for the app. */
    private Challenge visible(String id) {
        return challenges.findById(id).filter(c -> c.getStatus() != ChallengeStatus.DRAFT)
                .orElseThrow(() -> ApiException.notFound("Výzva nenalezena"));
    }

    static ChallengeProgressDto toDto(Challenge c, String familyId, ChallengeProgress row, Instant now) {
        boolean over = now.isAfter(c.getSyncGraceUntil());
        if (row == null) {
            int target = switch (c.getGoalKind()) {
                case TOTAL -> c.getTarget();
                case DAILY -> c.getRequiredDays();
                case MANUAL -> 1;
            };
            return new ChallengeProgressDto(c.getId(), familyId, "manual", 0, target,
                    c.getGoalKind() == GoalKind.DAILY ? 0 : null, over ? "failed" : "in_progress", null);
        }
        // The nightly job may not have run yet: past the grace period, unfinished means failed.
        ProgressStatus status = row.getStatus() == ProgressStatus.IN_PROGRESS && over ? ProgressStatus.FAILED : row.getStatus();
        return new ChallengeProgressDto(c.getId(), familyId, row.getSource().name().toLowerCase(Locale.ROOT),
                row.getCurrent(), row.getTarget(), row.getCompletedDays(),
                status.name().toLowerCase(Locale.ROOT), row.getCompletedAt());
    }
}
