package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.Challenge;
import cz.hopik4kids.cms.familyapp.domain.ChallengeStatus;
import cz.hopik4kids.cms.familyapp.domain.ChallengeType;
import cz.hopik4kids.cms.familyapp.domain.GoalKind;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.WorkoutType;
import cz.hopik4kids.cms.familyapp.domain.ProgressStatus;
import cz.hopik4kids.cms.familyapp.push.ChallengeAnnouncer;
import cz.hopik4kids.cms.familyapp.repository.ChallengeProgressRepository;
import cz.hopik4kids.cms.familyapp.repository.ChallengeRepository;
import cz.hopik4kids.cms.familyapp.web.dto.AdminChallengeDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminChallengeRequest;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.EnumParser;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Admin "Výzvy" (docs/family-app.md §6): draft → publish → archive, with participation stats. */
@Service
public class AdminChallengeService {

    static final int MAX_DAYS = 92;
    static final int MAX_POINTS = 10_000;
    static final int MAX_TARGET = 10_000_000;

    private final ChallengeRepository challenges;
    private final ChallengeProgressRepository progress;
    private final AuditService audit;
    private final ChallengeAnnouncer announcer;

    public AdminChallengeService(ChallengeRepository challenges, ChallengeProgressRepository progress, AuditService audit,
                                 ChallengeAnnouncer announcer) {
        this.challenges = challenges;
        this.progress = progress;
        this.audit = audit;
        this.announcer = announcer;
    }

    @Transactional(readOnly = true)
    public List<AdminChallengeDto> list(String status) {
        List<Challenge> rows = status == null || status.isBlank()
                ? challenges.findAllByOrderByStartsOnDesc()
                : challenges.findByStatusOrderByStartsOnDesc(EnumParser.parse(ChallengeStatus.class, status, "status"));
        return rows.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public AdminChallengeDto get(String id) {
        return toDto(find(id));
    }

    @Transactional
    public AdminChallengeDto create(AdminChallengeRequest req) {
        Challenge c = new Challenge();
        apply(c, req);
        c = challenges.save(c);
        audit.record("familyapp.challenge.create", "Challenge", c.getId());
        return toDto(c);
    }

    @Transactional
    public AdminChallengeDto update(String id, AdminChallengeRequest req) {
        Challenge c = find(id);
        if (c.getStatus() != ChallengeStatus.DRAFT) {
            throw ApiException.conflict("CHALLENGE_NOT_DRAFT", "Upravit jde jen koncept výzvy");
        }
        apply(c, req);
        c = challenges.save(c);
        audit.record("familyapp.challenge.update", "Challenge", c.getId());
        return toDto(c);
    }

    @Transactional
    public AdminChallengeDto publish(String id) {
        Challenge c = find(id);
        if (c.getStatus() != ChallengeStatus.DRAFT) {
            throw ApiException.conflict("CHALLENGE_NOT_DRAFT", "Zveřejnit jde jen koncept výzvy");
        }
        if (c.getEndsOn().isBefore(FamilyTime.today(Instant.now()))) {
            throw ApiException.conflict("CHALLENGE_ENDED", "Výzva už skončila, uprav nejdřív termín");
        }
        c.setStatus(ChallengeStatus.PUBLISHED);
        c.setPublishedAt(Instant.now());
        announcer.onPublish(c, Instant.now()); // push now if it already started, else the 08:00 job
        c = challenges.save(c);
        audit.record("familyapp.challenge.publish", "Challenge", c.getId());
        return toDto(c);
    }

    @Transactional
    public AdminChallengeDto archive(String id) {
        Challenge c = find(id);
        if (c.getStatus() == ChallengeStatus.ARCHIVED) {
            throw ApiException.conflict("CHALLENGE_ARCHIVED", "Výzva už je archivovaná");
        }
        c.setStatus(ChallengeStatus.ARCHIVED);
        c = challenges.save(c);
        // Families lose the challenge right away, so unfinished progress ends as failed (completed stays).
        int failed = progress.failUnfinished(c.getId(), Instant.now());
        audit.record("familyapp.challenge.archive", "Challenge", c.getId(), "{\"failedProgress\":" + failed + "}");
        return toDto(c);
    }

    /** Only a draft can be deleted (nobody could have taken part). */
    @Transactional
    public void delete(String id) {
        Challenge c = find(id);
        if (c.getStatus() != ChallengeStatus.DRAFT) {
            throw ApiException.conflict("CHALLENGE_NOT_DRAFT", "Smazat jde jen koncept, zveřejněnou výzvu archivuj");
        }
        challenges.delete(c);
        audit.record("familyapp.challenge.delete", "Challenge", id);
    }

    private void apply(Challenge c, AdminChallengeRequest req) {
        if (req == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        ChallengeType type = EnumParser.parseRequired(ChallengeType.class, req.type(), "type");
        GoalKind kind = EnumParser.parseRequired(GoalKind.class, req.goalKind(), "goalKind");
        String title = req.title() == null ? "" : req.title().trim();
        if (title.isEmpty() || title.length() > 200) {
            throw ApiException.badRequest("MISSING_TITLE", "Název výzvy je povinný (max 200 znaků)");
        }
        String description = req.description() == null ? "" : req.description().trim();
        if (description.length() > 2000) {
            throw ApiException.badRequest("INVALID_DESCRIPTION", "Popis může mít nejvýš 2000 znaků");
        }
        if (req.startsOn() == null || req.endsOn() == null) {
            throw ApiException.badRequest("MISSING_DATES", "Vyplň začátek i konec výzvy");
        }
        if (req.startsOn().isAfter(req.endsOn())) {
            throw ApiException.badRequest("INVALID_DATES", "Začátek musí být před koncem výzvy");
        }
        long days = ChronoUnit.DAYS.between(req.startsOn(), req.endsOn()) + 1;
        if (days > MAX_DAYS) {
            throw ApiException.badRequest("INVALID_DATES", "Výzva může trvat nejvýš " + MAX_DAYS + " dní");
        }
        if (req.points() == null || req.points() < 1 || req.points() > MAX_POINTS) {
            throw ApiException.badRequest("INVALID_POINTS", "Body musí být mezi 1 a " + MAX_POINTS);
        }
        Set<ProfileKind> audiences = audiences(req.audiences());
        Set<WorkoutType> workoutTypes = workoutTypes(req.workoutTypes());
        if (workoutTypes != null && !type.isWorkout()) {
            throw ApiException.badRequest("INVALID_WORKOUT_TYPES", "Typy tréninků jdou vybrat jen u výzev z tréninků");
        }
        if ((type == ChallengeType.MANUAL) != (kind == GoalKind.MANUAL)) {
            throw ApiException.badRequest("INVALID_GOAL", "Ruční výzva má ruční cíl, ostatní celkový nebo denní");
        }
        Integer target = null;
        Integer dailyTarget = null;
        Integer requiredDays = null;
        switch (kind) {
            case TOTAL -> {
                target = positive(req.target(), MAX_TARGET, "target", "Vyplň cíl výzvy");
                if (req.dailyTarget() != null || req.requiredDays() != null) {
                    throw ApiException.badRequest("INVALID_GOAL", "Celkový cíl nemá denní cíl ani počet dní");
                }
            }
            case DAILY -> {
                dailyTarget = positive(req.dailyTarget(), MAX_TARGET, "dailyTarget", "Vyplň denní cíl");
                requiredDays = positive(req.requiredDays(), (int) days, "requiredDays",
                        "Počet dní musí být 1 až " + days + " (délka výzvy)");
                if (req.target() != null) {
                    throw ApiException.badRequest("INVALID_GOAL", "Denní cíl nemá celkový cíl");
                }
            }
            case MANUAL -> {
                if (req.target() != null || req.dailyTarget() != null || req.requiredDays() != null) {
                    throw ApiException.badRequest("INVALID_GOAL", "Ruční výzva nemá číselný cíl");
                }
            }
        }
        Instant endOfLastDay = FamilyTime.startOf(req.endsOn().plusDays(1));
        Instant grace = req.syncGraceUntil() != null ? req.syncGraceUntil()
                : req.endsOn().plusDays(1).atTime(LocalTime.NOON).atZone(FamilyTime.ZONE).toInstant();
        if (grace.isBefore(endOfLastDay)) {
            throw ApiException.badRequest("INVALID_GRACE", "Lhůta na synchronizaci musí skončit až po posledním dni výzvy");
        }

        c.setType(type);
        c.setGoalKind(kind);
        c.setTitle(title);
        c.setDescription(description);
        c.setTarget(target);
        c.setDailyTarget(dailyTarget);
        c.setRequiredDays(requiredDays);
        c.setStartsOn(req.startsOn());
        c.setEndsOn(req.endsOn());
        c.setSyncGraceUntil(grace);
        c.setPoints(req.points());
        c.setAudiences(audiences);
        c.setWorkoutTypes(workoutTypes);
    }

    /** Missing = everyone (v1 forms); an explicit empty list is an error (docs/app-v2.md §2: never empty). */
    private static Set<ProfileKind> audiences(List<String> raw) {
        if (raw == null) {
            return EnumSet.allOf(ProfileKind.class);
        }
        Set<ProfileKind> out = EnumSet.noneOf(ProfileKind.class);
        raw.forEach(v -> out.add(EnumParser.parseRequired(ProfileKind.class, v, "audiences")));
        if (out.isEmpty()) {
            throw ApiException.badRequest("INVALID_AUDIENCES", "Vyber, pro koho výzva je");
        }
        return out;
    }

    /** Missing or empty = every type. */
    private static Set<WorkoutType> workoutTypes(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        Set<WorkoutType> out = EnumSet.noneOf(WorkoutType.class);
        raw.forEach(v -> out.add(EnumParser.parseRequired(WorkoutType.class, v, "workoutTypes")));
        return out;
    }

    private static int positive(Integer v, int max, String field, String message) {
        if (v == null || v < 1 || v > max) {
            throw ApiException.badRequest("INVALID_" + field.toUpperCase(), message);
        }
        return v;
    }

    private AdminChallengeDto toDto(Challenge c) {
        return AdminChallengeDto.from(c, progress.countByChallengeId(c.getId()),
                progress.countByChallengeIdAndStatus(c.getId(), ProgressStatus.COMPLETED));
    }

    private Challenge find(String id) {
        return challenges.findById(id).orElseThrow(() -> ApiException.notFound("Výzva nenalezena"));
    }
}
