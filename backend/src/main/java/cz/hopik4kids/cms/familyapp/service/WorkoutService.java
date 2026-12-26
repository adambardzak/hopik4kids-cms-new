package cz.hopik4kids.cms.familyapp.service;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.core.service.MediaService;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.ReactionKind;
import cz.hopik4kids.cms.familyapp.domain.Workout;
import cz.hopik4kids.cms.familyapp.domain.WorkoutParticipant;
import cz.hopik4kids.cms.familyapp.domain.WorkoutPhoto;
import cz.hopik4kids.cms.familyapp.domain.WorkoutReaction;
import cz.hopik4kids.cms.familyapp.domain.WorkoutSource;
import cz.hopik4kids.cms.familyapp.domain.WorkoutType;
import cz.hopik4kids.cms.familyapp.push.CrewAnnouncer;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutParticipantRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutPhotoRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutReactionRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.ImportItem;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.ImportRequest;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.ImportResult;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.NewWorkoutRequest;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Photo;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.WorkoutPage;
import cz.hopik4kids.cms.familyapp.workouts.PhotoProcessor;
import cz.hopik4kids.cms.familyapp.workouts.PhotoStore;
import cz.hopik4kids.cms.familyapp.workouts.PhotoUrls;
import cz.hopik4kids.cms.familyapp.workouts.Polyline;
import cz.hopik4kids.cms.familyapp.workouts.Polyline.Point;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Workouts (docs/app-v2.md §1, §3, §4): import from Apple Health / Health Connect, recording in the app, the
 * household's list and the crews' feed, detail, edits, soft delete, photos and reactions. Every write takes the
 * household row lock first; after a workout changes, each participant's daily XP cap is re-distributed, its open
 * challenges re-evaluated and its XP/level recomputed (all idempotent, see {@link XpService}).
 */
@Service
public class WorkoutService {

    public static final int PAGE_SIZE = 20;
    public static final int MAX_IMPORT_ITEMS = 100;
    public static final int MIN_DURATION_SEC = 3 * 60;
    public static final int MAX_DURATION_SEC = 12 * 60 * 60;
    public static final int MAX_PARTICIPANTS = 12;
    public static final int MAX_PHOTOS = 4;
    public static final long MAX_PHOTO_BYTES = 15L * 1024 * 1024;
    static final int TITLE_MAX = 80;
    static final int EXTERNAL_ID_MAX = 128;
    static final int ROUTE_MAX_CHARS = 500_000;
    static final int MAX_DISTANCE_M = 1_000_000;
    static final int MAX_ELEVATION_M = 30_000;
    static final int MAX_CALORIES = 30_000;
    /** A clock a bit ahead on the phone is fine. */
    static final Duration FUTURE_SKEW = Duration.ofMinutes(10);

    private final WorkoutRepository workouts;
    private final WorkoutParticipantRepository participants;
    private final WorkoutPhotoRepository photos;
    private final WorkoutReactionRepository reactions;
    private final AppFamilyRepository families;
    private final AppProfileRepository profiles;
    private final Profiles profileLookup;
    private final CrewService crews;
    private final XpService xp;
    private final ChallengeEvaluator evaluator;
    private final MediaService media;
    private final PhotoStore photoStore;
    private final PhotoUrls photoUrls;
    private final CrewAnnouncer announcer;
    private final WorkoutViews views;

    public WorkoutService(WorkoutRepository workouts, WorkoutParticipantRepository participants,
                          WorkoutPhotoRepository photos, WorkoutReactionRepository reactions,
                          AppFamilyRepository families, AppProfileRepository profiles, Profiles profileLookup,
                          CrewService crews, XpService xp, ChallengeEvaluator evaluator, MediaService media,
                          PhotoStore photoStore, PhotoUrls photoUrls, CrewAnnouncer announcer,
                          WorkoutViews views) {
        this.workouts = workouts;
        this.participants = participants;
        this.photos = photos;
        this.reactions = reactions;
        this.families = families;
        this.profiles = profiles;
        this.profileLookup = profileLookup;
        this.crews = crews;
        this.xp = xp;
        this.evaluator = evaluator;
        this.media = media;
        this.photoStore = photoStore;
        this.photoUrls = photoUrls;
        this.announcer = announcer;
        this.views = views;
    }

    // --- import (§3.2) ---

    /**
     * Imports a batch for the signed-in parent's adult profile (the phone owner). Dedup by {@code externalId}
     * within the household, deleted workouts included (never imported again). Items shorter than 3 min, longer
     * than 12 h or otherwise invalid are skipped, not an error: the phone just sends what Health has.
     * <p>The same workout from two sources (recorded in the app and on a watch, or a copy another app wrote to
     * Health) is skipped too, see {@link #duplicateOf}. The richest copy in a batch wins; a recording from the app
     * keeps its route and only gains the watch's heart rate and calories.
     */
    @Transactional
    public ImportResult importBatch(FamilyPrincipal p, ImportRequest req) {
        if (req == null || req.items() == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        if (req.items().size() > MAX_IMPORT_ITEMS) {
            throw ApiException.badRequest("TOO_MANY_ITEMS", "Najednou jde poslat nejvýš " + MAX_IMPORT_ITEMS + " tréninků");
        }
        WorkoutSource source = switch (req.source() == null ? "healthkit" : req.source().toLowerCase(Locale.ROOT)) {
            case "healthkit" -> WorkoutSource.HEALTHKIT;
            case "health_connect" -> WorkoutSource.HEALTH_CONNECT;
            default -> throw ApiException.badRequest("INVALID_SOURCE", "Neplatný zdroj dat");
        };
        Instant now = Instant.now();
        lockFamily(p);
        AppProfile owner = importProfile(p, req.profileId());

        Set<String> ids = req.items().stream().filter(i -> i != null && i.externalId() != null)
                .map(i -> i.externalId().trim()).collect(Collectors.toSet());
        Set<String> seen = ids.isEmpty() ? new HashSet<>()
                : new HashSet<>(workouts.findExistingExternalIds(p.familyId(), ids));
        int imported = 0;
        int skipped = 0;
        List<Workout> candidates = new ArrayList<>();
        for (ImportItem item : req.items()) {
            Workout w = item == null ? null : fromImport(item, now);
            if (w == null || !seen.add(w.getExternalId())) {
                skipped++;
            } else {
                candidates.add(w);
            }
        }
        candidates.sort(RICHEST_FIRST);
        List<Workout> taken = candidates.isEmpty() ? new ArrayList<>() : new ArrayList<>(workouts.findOfProfileBetween(
                owner.getId(),
                candidates.stream().map(Workout::getStartedAt).min(Instant::compareTo).orElseThrow()
                        .minus(Duration.ofSeconds(MAX_DURATION_SEC)),
                candidates.stream().map(Workout::getEndedAt).max(Instant::compareTo).orElseThrow()));
        Set<LocalDate> days = new TreeSet<>();
        for (Workout w : candidates) {
            Workout same = duplicateOf(w, taken);
            if (same != null) {
                enrich(same, w);
                skipped++;
                continue;
            }
            w.setFamilyId(p.familyId());
            w.setSource(source);
            w.setCreatedByParentId(p.parentId());
            w = workouts.save(w);
            WorkoutParticipant wp = new WorkoutParticipant();
            wp.setWorkoutId(w.getId());
            wp.setProfileId(owner.getId());
            participants.save(wp);
            days.add(FamilyTime.today(w.getStartedAt()));
            taken.add(w);
            imported++;
        }
        workouts.flush();
        participants.flush();
        if (imported > 0) {
            afterChange(List.of(owner), days, now);
        }
        return new ImportResult(imported, skipped);
    }

    /** Route first, then heart rate, then the longer one. */
    private static final Comparator<Workout> RICHEST_FIRST = Comparator
            .comparing((Workout w) -> w.getRoute() == null)
            .thenComparing(w -> w.getAvgHeartRate() == null)
            .thenComparing(Workout::getDurationSec, Comparator.reverseOrder());

    /**
     * The workout among {@code others} that {@code w} is a copy of: the two overlap for at least half of the shorter
     * one. Type is ignored (a watch may call a run a walk). Null when there's none.
     */
    static Workout duplicateOf(Workout w, List<Workout> others) {
        for (Workout o : others) {
            long overlap = Duration.between(
                    w.getStartedAt().isAfter(o.getStartedAt()) ? w.getStartedAt() : o.getStartedAt(),
                    w.getEndedAt().isBefore(o.getEndedAt()) ? w.getEndedAt() : o.getEndedAt()).getSeconds();
            long shorter = Math.min(Duration.between(w.getStartedAt(), w.getEndedAt()).getSeconds(),
                    Duration.between(o.getStartedAt(), o.getEndedAt()).getSeconds());
            if (overlap > 0 && overlap * 2 >= shorter) {
                return o;
            }
        }
        return null;
    }

    /**
     * A recording from the app gains what only the watch measured. It also takes the Health id, so the next import
     * recognises the copy by id. Nothing else changes: the route, times and XP stay.
     */
    private void enrich(Workout kept, Workout copy) {
        if (kept.getId() == null || kept.getSource() != WorkoutSource.APP) {
            return;
        }
        boolean changed = false;
        if (kept.getAvgHeartRate() == null && copy.getAvgHeartRate() != null) {
            kept.setAvgHeartRate(copy.getAvgHeartRate());
            changed = true;
        }
        if (kept.getMaxHeartRate() == null && copy.getMaxHeartRate() != null) {
            kept.setMaxHeartRate(copy.getMaxHeartRate());
            changed = true;
        }
        if (kept.getCalories() == null && copy.getCalories() != null) {
            kept.setCalories(copy.getCalories());
            changed = true;
        }
        if (kept.getExternalId() == null) {
            kept.setExternalId(copy.getExternalId());
            changed = true;
        }
        if (changed) {
            workouts.save(kept);
        }
    }

    /** The phone owner's adult profile: {@code profileId} must be it; missing = it, if there is one. */
    private AppProfile importProfile(FamilyPrincipal p, String profileId) {
        AppProfile mine = profiles.findByParentId(p.parentId()).orElse(null);
        if (profileId != null && !profileId.isBlank()) {
            AppProfile asked = profileLookup.own(p.familyId(), profileId.trim());
            if (mine == null || !mine.getId().equals(asked.getId())) {
                throw ApiException.badRequest("INVALID_PROFILE", "Tréninky ze Zdraví patří vašemu dospělému profilu");
            }
            return asked;
        }
        if (mine == null) {
            throw ApiException.conflict("ADULT_PROFILE_REQUIRED", "Nejdřív si prosím založte svůj profil");
        }
        return mine;
    }

    /** Null when the item doesn't pass (skipped). */
    private static Workout fromImport(ImportItem i, Instant now) {
        String externalId = i.externalId() == null ? "" : i.externalId().trim();
        if (externalId.isEmpty() || externalId.length() > EXTERNAL_ID_MAX) {
            return null;
        }
        try {
            Workout w = base(parseType(i.type()), i.startedAt(), i.endedAt(), i.durationSec(), i.movingSec(),
                    i.distanceM(), i.elevationGainM(), i.route(), now);
            w.setExternalId(externalId);
            w.setAvgHeartRate(optional(i.avgHeartRate(), 20, 250, "avgHeartRate"));
            w.setMaxHeartRate(optional(i.maxHeartRate(), 20, 250, "maxHeartRate"));
            w.setCalories(optional(i.calories(), 0, MAX_CALORIES, "calories"));
            return w;
        } catch (ApiException e) {
            return null;
        }
    }

    // --- recorded in the app ---

    @Transactional
    public cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Workout record(FamilyPrincipal p, NewWorkoutRequest req) {
        if (req == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        Instant now = Instant.now();
        Workout w = base(parseType(req.type()), req.startedAt(), req.endedAt(), req.durationSec(), req.movingSec(),
                req.distanceM(), req.elevationGainM(), req.route(), now);
        w.setTitle(title(req.title()));
        lockFamily(p);
        List<AppProfile> who = participantsOf(p, req.participantIds());
        w.setFamilyId(p.familyId());
        w.setSource(WorkoutSource.APP);
        w.setCreatedByParentId(p.parentId());
        w = workouts.saveAndFlush(w);
        for (AppProfile pr : who) {
            WorkoutParticipant wp = new WorkoutParticipant();
            wp.setWorkoutId(w.getId());
            wp.setProfileId(pr.getId());
            participants.save(wp);
        }
        participants.flush();
        afterChange(who, Set.of(FamilyTime.today(w.getStartedAt())), now);
        return views.one(w, p.familyId(), null);
    }

    private List<AppProfile> participantsOf(FamilyPrincipal p, List<String> ids) {
        Set<String> unique = ids == null ? Set.of() : ids.stream().filter(x -> x != null && !x.isBlank())
                .map(String::trim).collect(Collectors.toCollection(LinkedHashSet::new));
        if (unique.isEmpty() || unique.size() > MAX_PARTICIPANTS) {
            throw ApiException.badRequest("INVALID_PARTICIPANTS", "Vyberte, kdo trénoval");
        }
        List<AppProfile> out = new ArrayList<>();
        for (String id : unique) {
            out.add(profiles.findByIdAndFamilyId(id, p.familyId()).orElseThrow(() ->
                    ApiException.badRequest("INVALID_PARTICIPANTS", "Trénovat můžou jen profily vaší domácnosti")));
        }
        return out;
    }

    // --- reading ---

    /** "Moje tréninky": the household's, or one profile's (of the household), newest first. */
    @Transactional(readOnly = true)
    public WorkoutPage mine(FamilyPrincipal p, String profileId, Instant before) {
        Instant cursor = before == null ? Instant.now().plus(Duration.ofDays(1)) : before;
        PageRequest page = PageRequest.of(0, PAGE_SIZE);
        List<Workout> list = profileId == null || profileId.isBlank()
                ? workouts.findHousehold(p.familyId(), cursor, page)
                : workouts.findOfProfile(profileLookup.own(p.familyId(), profileId.trim()).getId(), cursor, page);
        return views.page(list, p.familyId(), null, PAGE_SIZE);
    }

    /** Workouts of all crews of all the household's profiles, the household's own included (§1). */
    @Transactional(readOnly = true)
    public WorkoutPage feed(FamilyPrincipal p, Instant before) {
        Instant cursor = before == null ? Instant.now().plus(Duration.ofDays(1)) : before;
        Set<String> mates = crews.crewmates(p.familyId());
        List<Workout> list = workouts.findFeed(p.familyId(), mates.isEmpty() ? Set.of("-") : mates, cursor,
                PageRequest.of(0, PAGE_SIZE));
        return views.page(list, p.familyId(), null, PAGE_SIZE);
    }

    @Transactional(readOnly = true)
    public cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Workout get(FamilyPrincipal p, String id) {
        Workout w = visible(p, id);
        return views.one(w, p.familyId(), null);
    }

    /**
     * Visibility (§3.5): the own household always; otherwise only a reader with a profile in a crew with one of
     * the participants. Anything else, and deleted workouts, is 404.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Workout visible(FamilyPrincipal p, String id) {
        Workout w = workouts.findById(id).filter(x -> x.getDeletedAt() == null).orElseThrow(WorkoutService::notFound);
        if (w.getFamilyId().equals(p.familyId())) {
            return w;
        }
        Set<String> mates = crews.crewmates(p.familyId());
        boolean shared = participants.findByWorkoutIdOrderByCreatedAtAscIdAsc(w.getId()).stream()
                .anyMatch(x -> mates.contains(x.getProfileId()));
        if (!shared) {
            throw notFound();
        }
        return w;
    }

    // --- editing ---

    /** {@code title} (empty clears it) and/or {@code type}; only the household's own. */
    @Transactional
    public cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Workout patch(FamilyPrincipal p, String id, JsonNode body) {
        lockFamily(p);
        Workout w = own(p, id);
        boolean retype = false;
        if (body != null && body.has("title")) {
            JsonNode t = body.get("title");
            w.setTitle(t.isNull() ? null : title(t.asText()));
        }
        if (body != null && body.has("type") && !body.get("type").isNull()) {
            WorkoutType type = parseType(body.get("type").asText());
            retype = type != w.getType();
            w.setType(type);
        }
        w = workouts.saveAndFlush(w);
        if (retype) {
            afterChange(participantProfiles(w), Set.of(), Instant.now()); // workout_* challenges may filter by type
        }
        return views.one(w, p.familyId(), null);
    }

    /**
     * Soft delete (§3.6): the XP goes, the daily cap is re-distributed, running challenges recalculated. The household
     * deleting its own workout also loses its photos, route and title for good; the row only keeps the import dedup.
     */
    @Transactional
    public void delete(FamilyPrincipal p, String id) {
        lockFamily(p);
        Workout w = own(p, id);
        forget(w);
        softDelete(w, Instant.now());
    }

    /**
     * Removes what is personal beyond the numbers: photos (rows and files), route and title. For a workout that is
     * going away; an admin removal keeps them for the report review instead. Caller holds the household lock.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void forget(Workout w) {
        List<WorkoutPhoto> pics = photos.findByWorkoutIdOrderByPositionAscIdAsc(w.getId());
        photos.deleteAll(pics);
        photos.flush();
        pics.forEach(this::deleteFile);
        w.setRoute(null);
        w.setRouteBbox(null);
        w.setTitle(null);
        workouts.saveAndFlush(w);
    }

    /** Also the admin's "Smazat" and removal after a report. Caller holds the household lock. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void softDelete(Workout w, Instant now) {
        if (w.getDeletedAt() != null) {
            return;
        }
        w.setDeletedAt(now);
        workouts.saveAndFlush(w);
        afterChange(participantProfiles(w), Set.of(FamilyTime.today(w.getStartedAt())), now);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockHousehold(String familyId) {
        families.lockById(familyId);
    }

    // --- photos (§3.7) ---

    /** Only workouts with an adult participant (403 {@code PHOTOS_ADULT_ONLY}), max 4 (409 {@code TOO_MANY_PHOTOS}). */
    @Transactional
    public Photo addPhoto(FamilyPrincipal p, String id, MultipartFile file) {
        lockFamily(p);
        Workout w = own(p, id);
        boolean adult = participantProfiles(w).stream().anyMatch(x -> x.getKind() == ProfileKind.ADULT);
        if (!adult) {
            throw ApiException.forbidden("PHOTOS_ADULT_ONLY", "Fotky jdou přidat jen k tréninkům dospělých");
        }
        if (photos.countByWorkoutIdAndRemovedAtIsNull(w.getId()) >= MAX_PHOTOS) {
            throw ApiException.conflict("TOO_MANY_PHOTOS", "K tréninku jdou přidat nejvýš " + MAX_PHOTOS + " fotky");
        }
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "Soubor je prázdný");
        }
        if (file.getSize() > MAX_PHOTO_BYTES) {
            throw ApiException.badRequest("FILE_TOO_LARGE", "Fotka může mít nejvýš 15 MB");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw ApiException.badRequest("UNSUPPORTED_IMAGE", "Fotku se nepodařilo načíst");
        }
        PhotoProcessor.Processed jpeg = PhotoProcessor.process(bytes);
        String fileName = photoStore.save(jpeg.jpeg());
        int position = photos.findByWorkoutIdOrderByPositionAscIdAsc(w.getId()).stream()
                .mapToInt(WorkoutPhoto::getPosition).max().orElse(-1) + 1;
        WorkoutPhoto photo = new WorkoutPhoto();
        photo.setWorkoutId(w.getId());
        photo.setFileName(fileName);
        photo.setPosition(position);
        photo = photos.saveAndFlush(photo);
        return new Photo(photo.getId(), photoUrls.forApp(photo));
    }

    @Transactional
    public void deletePhoto(FamilyPrincipal p, String id, String photoId) {
        lockFamily(p);
        Workout w = own(p, id);
        WorkoutPhoto photo = photos.findByIdAndWorkoutId(photoId, w.getId())
                .orElseThrow(() -> ApiException.notFound("Fotka nenalezena"));
        photos.delete(photo);
        photos.flush();
        deleteFile(photo);
    }

    /** The photo's file (private store) or legacy media row. Call after the row is gone. */
    public void deleteFile(WorkoutPhoto photo) {
        if (photo.getFileName() != null) {
            photoStore.delete(photo.getFileName());
        }
        if (photo.getMediaId() != null) {
            media.deleteStored(photo.getMediaId());
        }
    }

    /**
     * The file behind a signed photo URL (see {@link PhotoUrls}). App URLs: only while the photo isn't removed and
     * its workout isn't deleted. Empty for anything else, so a wrong guess looks like a missing photo.
     */
    @Transactional(readOnly = true)
    public Optional<Path> photoFile(String photoId, long expiresAt, boolean admin, String signature) {
        if (!photoUrls.verify(photoId, expiresAt, admin, signature)) {
            return Optional.empty();
        }
        return photos.findById(photoId)
                .filter(x -> admin || (x.getRemovedAt() == null && workouts.findById(x.getWorkoutId())
                        .map(w -> w.getDeletedAt() == null).orElse(false)))
                .flatMap(x -> photoStore.find(x.getFileName()));
    }

    // --- reactions ---

    /** Idempotent; {@code profileId} = who of my household reacts, the workout must be visible to me. */
    @Transactional
    public void react(FamilyPrincipal p, String id, String rawKind, String profileId, boolean on) {
        ReactionKind kind = parseReaction(rawKind);
        Workout w = visible(p, id);
        AppProfile who = profileLookup.require(p, profileId);
        if (on) {
            if (!reactions.existsByWorkoutIdAndProfileIdAndKind(w.getId(), who.getId(), kind)) {
                WorkoutReaction r = new WorkoutReaction();
                r.setWorkoutId(w.getId());
                r.setProfileId(who.getId());
                r.setKind(kind);
                reactions.saveAndFlush(r);
                announcer.reacted(w, who, kind, Instant.now());
            }
        } else {
            reactions.deleteOne(w.getId(), who.getId(), kind);
        }
    }

    // --- helpers ---

    /** Re-distributes the daily XP cap, re-evaluates challenges and recomputes XP of every given profile. */
    private void afterChange(List<AppProfile> who, Set<LocalDate> days, Instant now) {
        for (AppProfile pr : who) {
            for (LocalDate day : days) {
                xp.reallocateDay(pr.getId(), day);
            }
            evaluator.evaluateOpen(pr, now);
            xp.recompute(pr.getId());
        }
    }

    private List<AppProfile> participantProfiles(Workout w) {
        List<String> ids = participants.findByWorkoutIdOrderByCreatedAtAscIdAsc(w.getId()).stream()
                .map(WorkoutParticipant::getProfileId).toList();
        Map<String, AppProfile> byId = profiles.findAllById(ids).stream()
                .collect(Collectors.toMap(AppProfile::getId, Function.identity()));
        return ids.stream().map(byId::get).filter(x -> x != null).toList();
    }

    /** The household's own, not deleted; others' are 404 like missing ones. */
    private Workout own(FamilyPrincipal p, String id) {
        return workouts.findById(id).filter(w -> w.getFamilyId().equals(p.familyId()) && w.getDeletedAt() == null)
                .orElseThrow(WorkoutService::notFound);
    }

    private void lockFamily(FamilyPrincipal p) {
        families.lockById(p.familyId()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                "UNAUTHENTICATED", "Účet už neexistuje, přihlaste se prosím znovu"));
    }

    /** Fields shared by imports and recordings; throws 400 on anything invalid. */
    private static Workout base(WorkoutType type, Instant startedAt, Instant endedAt, Double durationSec,
                                Double movingSec, Double distanceM, Double elevationGainM, String route, Instant now) {
        if (startedAt == null || endedAt == null || !startedAt.isBefore(endedAt)) {
            throw ApiException.badRequest("INVALID_TIME", "Začátek musí být před koncem tréninku");
        }
        if (endedAt.isAfter(now.plus(FUTURE_SKEW))) {
            throw ApiException.badRequest("FUTURE_DATE", "Trénink z budoucnosti nejde uložit");
        }
        long span = Duration.between(startedAt, endedAt).getSeconds();
        int duration = durationSec == null ? (int) Math.min(Integer.MAX_VALUE, span)
                : required(durationSec, 0, Integer.MAX_VALUE, "durationSec");
        if (duration < MIN_DURATION_SEC || duration > MAX_DURATION_SEC || span > MAX_DURATION_SEC + 60) {
            throw ApiException.badRequest("INVALID_DURATION", "Trénink musí trvat 3 minuty až 12 hodin");
        }
        if (duration > span + 60) {
            throw ApiException.badRequest("INVALID_DURATION", "Délka tréninku nesedí se začátkem a koncem");
        }
        Integer moving = optional(movingSec, 0, duration, "movingSec");
        Workout w = new Workout();
        w.setType(type);
        w.setStartedAt(startedAt);
        w.setEndedAt(endedAt);
        w.setDurationSec(duration);
        w.setMovingSec(moving);
        w.setDistanceM(optional(distanceM, 0, MAX_DISTANCE_M, "distanceM"));
        w.setElevationGainM(optional(elevationGainM, 0, MAX_ELEVATION_M, "elevationGainM"));
        applyRoute(w, route);
        return w;
    }

    /** Validates the polyline (precision 5) and stores its bounding box. */
    private static void applyRoute(Workout w, String route) {
        if (route == null || route.isEmpty()) {
            return;
        }
        if (route.length() > ROUTE_MAX_CHARS) {
            throw ApiException.badRequest("INVALID_ROUTE", "Trasa je příliš dlouhá");
        }
        List<Point> points;
        try {
            points = Polyline.decode(route);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_ROUTE", "Neplatná trasa");
        }
        if (points.isEmpty()) {
            return;
        }
        double minLat = 90;
        double minLng = 180;
        double maxLat = -90;
        double maxLng = -180;
        for (Point pt : points) {
            minLat = Math.min(minLat, pt.lat());
            maxLat = Math.max(maxLat, pt.lat());
            minLng = Math.min(minLng, pt.lng());
            maxLng = Math.max(maxLng, pt.lng());
        }
        w.setRoute(route);
        w.setRouteBbox(String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", minLat, minLng, maxLat, maxLng));
    }

    static WorkoutType parseType(String raw) {
        try {
            return WorkoutType.valueOf((raw == null ? "" : raw.trim()).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_TYPE", "Neplatný typ tréninku");
        }
    }

    static ReactionKind parseReaction(String raw) {
        try {
            return ReactionKind.valueOf((raw == null ? "" : raw.trim()).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_REACTION", "Neplatná reakce");
        }
    }

    private static String title(String raw) {
        String t = raw == null ? "" : raw.trim();
        if (t.length() > TITLE_MAX) {
            throw ApiException.badRequest("INVALID_TITLE", "Název může mít nejvýš " + TITLE_MAX + " znaků");
        }
        return t.isEmpty() ? null : t;
    }

    private static int required(Double v, int min, int max, String field) {
        if (v == null || v.isNaN() || v < min || v > max) {
            throw ApiException.badRequest("INVALID_" + field.toUpperCase(Locale.ROOT), field + " je mimo rozsah");
        }
        return (int) Math.round(v);
    }

    private static Integer optional(Double v, int min, int max, String field) {
        return v == null ? null : required(v, min, max, field);
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "WORKOUT_NOT_FOUND", "Trénink nenalezen");
    }
}
