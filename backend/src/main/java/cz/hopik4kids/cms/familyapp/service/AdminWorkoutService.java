package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ContentReport;
import cz.hopik4kids.cms.familyapp.domain.ReactionKind;
import cz.hopik4kids.cms.familyapp.domain.Workout;
import cz.hopik4kids.cms.familyapp.domain.WorkoutParticipant;
import cz.hopik4kids.cms.familyapp.domain.WorkoutPhoto;
import cz.hopik4kids.cms.familyapp.domain.WorkoutReaction;
import cz.hopik4kids.cms.familyapp.domain.WorkoutSource;
import cz.hopik4kids.cms.familyapp.domain.WorkoutType;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.ContentReportRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutParticipantRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutPhotoRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutReactionRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminParticipant;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminPhoto;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminReportRow;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminWorkoutDetail;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminWorkoutRow;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Reactions;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.EnumParser;
import cz.hopik4kids.cms.kernel.web.PageResponse;
import cz.hopik4kids.cms.usersrbac.domain.User;
import cz.hopik4kids.cms.usersrbac.repository.UserRepository;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import cz.hopik4kids.cms.familyapp.workouts.PhotoUrls;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Admin "Tréninky" (docs/app-v2.md §5): list with filters, detail with the full route, deletion. */
@Service
public class AdminWorkoutService {

    private final WorkoutRepository workouts;
    private final WorkoutParticipantRepository participants;
    private final WorkoutPhotoRepository photos;
    private final WorkoutReactionRepository reactions;
    private final ContentReportRepository reports;
    private final AppProfileRepository profiles;
    private final WorkoutService workoutService;
    private final PhotoUrls photoUrls;
    private final UserRepository users;
    private final AuditService audit;

    public AdminWorkoutService(WorkoutRepository workouts, WorkoutParticipantRepository participants,
                               WorkoutPhotoRepository photos, WorkoutReactionRepository reactions,
                               ContentReportRepository reports, AppProfileRepository profiles,
                               WorkoutService workoutService, PhotoUrls photoUrls, UserRepository users,
                               AuditService audit) {
        this.workouts = workouts;
        this.participants = participants;
        this.photos = photos;
        this.reactions = reactions;
        this.reports = reports;
        this.profiles = profiles;
        this.workoutService = workoutService;
        this.photoUrls = photoUrls;
        this.users = users;
        this.audit = audit;
    }

    /**
     * Newest first; {@code from}/{@code to} are Prague days (inclusive) of the start. Deleted workouts only with
     * {@code deleted=true}. {@code page} is 1-based, {@code pageSize} 1..200 (default 50).
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminWorkoutRow> list(String type, String source, LocalDate from, LocalDate to,
                                              Boolean deleted, Integer page, Integer pageSize) {
        WorkoutType t = EnumParser.parse(WorkoutType.class, blank(type), "type");
        WorkoutSource src = EnumParser.parse(WorkoutSource.class, blank(source), "source");
        boolean withDeleted = Boolean.TRUE.equals(deleted);
        int size = pageSize == null ? 50 : Math.max(1, Math.min(200, pageSize));
        int pg = page == null ? 1 : Math.max(1, page);
        Specification<Workout> spec = (root, q, cb) -> {
            List<Predicate> and = new ArrayList<>();
            if (t != null) {
                and.add(cb.equal(root.get("type"), t));
            }
            if (src != null) {
                and.add(cb.equal(root.get("source"), src));
            }
            if (from != null) {
                and.add(cb.greaterThanOrEqualTo(root.get("startedAt"), FamilyTime.startOf(from)));
            }
            if (to != null) {
                and.add(cb.lessThan(root.get("startedAt"), FamilyTime.startOf(to.plusDays(1))));
            }
            and.add(withDeleted ? cb.isNotNull(root.get("deletedAt")) : cb.isNull(root.get("deletedAt")));
            return cb.and(and.toArray(Predicate[]::new));
        };
        Page<Workout> result = workouts.findAll(spec,
                PageRequest.of(pg - 1, size, Sort.by(Sort.Order.desc("startedAt"), Sort.Order.desc("id"))));
        return new PageResponse<>(rows(result.getContent()), result.getTotalElements(), pg, size);
    }

    /** Rows for a list of workouts (also the household detail); participants as nicknames. */
    @Transactional(readOnly = true)
    public List<AdminWorkoutRow> rows(List<Workout> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        List<String> ids = list.stream().map(Workout::getId).toList();
        Map<String, List<WorkoutParticipant>> parts = participants.findByWorkoutIdIn(ids).stream()
                .collect(Collectors.groupingBy(WorkoutParticipant::getWorkoutId));
        Map<String, AppProfile> byId = profiles.findAllById(parts.values().stream().flatMap(List::stream)
                .map(WorkoutParticipant::getProfileId).distinct().toList()).stream()
                .collect(Collectors.toMap(AppProfile::getId, Function.identity()));
        Map<String, Long> photoCount = photos.findByWorkoutIdIn(ids).stream().filter(x -> x.getRemovedAt() == null)
                .collect(Collectors.groupingBy(WorkoutPhoto::getWorkoutId, Collectors.counting()));
        return list.stream().map(w -> new AdminWorkoutRow(w.getId(), w.getFamilyId(), w.getType().api(),
                w.getSource().api(), w.getStartedAt(), w.getDurationSec(), w.getDistanceM(), w.getTitle(),
                parts.getOrDefault(w.getId(), List.of()).stream().map(x -> byId.get(x.getProfileId()))
                        .filter(x -> x != null).map(AppProfile::getNickname).toList(),
                photoCount.getOrDefault(w.getId(), 0L).intValue(), w.getRoute() != null, w.getDeletedAt(),
                w.getCreatedAt())).toList();
    }

    @Transactional(readOnly = true)
    public AdminWorkoutDetail detail(String id) {
        Workout w = find(id);
        List<WorkoutParticipant> parts = participants.findByWorkoutIdOrderByCreatedAtAscIdAsc(id);
        Map<String, AppProfile> byId = profiles.findAllById(parts.stream().map(WorkoutParticipant::getProfileId).toList())
                .stream().collect(Collectors.toMap(AppProfile::getId, Function.identity()));
        List<AdminParticipant> who = parts.stream().filter(x -> byId.containsKey(x.getProfileId())).map(x -> {
            AppProfile p = byId.get(x.getProfileId());
            return new AdminParticipant(p.getId(), p.getNickname(), p.getAvatar(), p.getKind().api(), x.getXpAwarded());
        }).toList();
        List<AdminPhoto> pics = photos.findByWorkoutIdOrderByPositionAscIdAsc(id).stream()
                .map(x -> new AdminPhoto(x.getId(), photoUrls.forAdmin(x), x.getRemovedAt())).toList();
        Map<ReactionKind, Long> counts = reactions.findByWorkoutIdIn(List.of(id)).stream()
                .collect(Collectors.groupingBy(WorkoutReaction::getKind, Collectors.counting()));
        List<AdminReportRow> reportRows = reports.findByWorkoutIdOrderByCreatedAtDesc(id).stream()
                .map(r -> reportRow(r, w)).toList();
        List<Double> bbox = w.getRouteBbox() == null ? null
                : Arrays.stream(w.getRouteBbox().split(",")).map(Double::valueOf).toList();
        return new AdminWorkoutDetail(w.getId(), w.getFamilyId(), w.getType().api(), w.getSource().api(),
                w.getExternalId(), w.getStartedAt(), w.getEndedAt(), w.getDurationSec(), w.getMovingSec(),
                w.getDistanceM(), w.getElevationGainM(), w.getAvgHeartRate(), w.getMaxHeartRate(), w.getCalories(),
                w.getTitle(), w.getRoute(), bbox, who, pics,
                new Reactions(counts.getOrDefault(ReactionKind.STRONG, 0L), counts.getOrDefault(ReactionKind.FIRE, 0L),
                        counts.getOrDefault(ReactionKind.CLAP, 0L)),
                reportRows, w.getDeletedAt(), w.getCreatedAt());
    }

    /** Soft delete with XP and challenge recalculation, like the household's own deletion. */
    @Transactional
    public void delete(String id) {
        Workout w = find(id);
        workoutService.lockHousehold(w.getFamilyId());
        if (w.getDeletedAt() != null) {
            throw ApiException.conflict("WORKOUT_DELETED", "Trénink už je smazaný");
        }
        workoutService.softDelete(w, Instant.now());
        audit.record("familyapp.workout.delete", "Workout", id);
    }

    AdminReportRow reportRow(ContentReport r, Workout w) {
        String photoUrl = r.getPhotoId() == null ? null
                : photos.findById(r.getPhotoId()).map(photoUrls::forAdmin).orElse(null);
        List<String> names = w == null ? List.of() : participants.findByWorkoutIdOrderByCreatedAtAscIdAsc(w.getId())
                .stream().map(x -> profiles.findById(x.getProfileId()).map(AppProfile::getNickname).orElse(null))
                .filter(x -> x != null).toList();
        return new AdminReportRow(r.getId(), r.getWorkoutId(), r.getPhotoId(), photoUrl,
                r.getReason().name().toLowerCase(Locale.ROOT), r.getNote(), r.getStatus().name().toLowerCase(Locale.ROOT),
                r.getCreatedAt(), r.getResolvedAt(),
                r.getResolvedBy() == null ? null : users.findById(r.getResolvedBy()).map(User::getName).orElse(null),
                w == null ? null : w.getTitle(), w == null ? null : w.getType().api(),
                w == null ? null : w.getStartedAt(), w == null ? null : w.getFamilyId(), names);
    }

    private Workout find(String id) {
        return workouts.findById(id).orElseThrow(() -> ApiException.notFound("Trénink nenalezen"));
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
