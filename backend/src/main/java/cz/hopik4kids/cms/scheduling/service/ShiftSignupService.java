package cz.hopik4kids.cms.scheduling.service;

import cz.hopik4kids.cms.core.domain.Program;
import cz.hopik4kids.cms.core.domain.ProgramStatus;
import cz.hopik4kids.cms.core.repository.ProgramRepository;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.scheduling.domain.ShiftKind;
import cz.hopik4kids.cms.scheduling.domain.ShiftSignup;
import cz.hopik4kids.cms.scheduling.domain.ShiftStatus;
import cz.hopik4kids.cms.scheduling.domain.LessonOverride;
import cz.hopik4kids.cms.scheduling.domain.LessonOverrideType;
import cz.hopik4kids.cms.scheduling.repository.ShiftSignupRepository;
import cz.hopik4kids.cms.scheduling.repository.LessonOverrideRepository;
import cz.hopik4kids.cms.scheduling.web.dto.ShiftSlotDto;
import cz.hopik4kids.cms.usersrbac.domain.User;
import cz.hopik4kids.cms.usersrbac.repository.UserRepository;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shift-signup (prd §7.4): trainers sign up for lesson occurrences (program + date).
 * Signups start as PENDING and are approved/rejected by an admin. Occurrences are expanded
 * from recurring programs via {@link ScheduleService} (no LessonInstance rows).
 */
@Service
public class ShiftSignupService {

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");
    private static final List<ShiftStatus> ACTIVE = List.of(ShiftStatus.PENDING, ShiftStatus.APPROVED);

    private final ShiftSignupRepository signups;
    private final ProgramRepository programs;
    private final UserRepository users;
    private final ScheduleService schedule;
    private final AuditService audit;
    private final LessonOverrideRepository overrides;
    private final WorkLogService workLogs;
    private final ShiftNoteService notes;

    public ShiftSignupService(ShiftSignupRepository signups, ProgramRepository programs,
                              UserRepository users, ScheduleService schedule, AuditService audit,
                              LessonOverrideRepository overrides,
                              WorkLogService workLogs, ShiftNoteService notes) {
        this.workLogs = workLogs;
        this.notes = notes;
        this.signups = signups;
        this.programs = programs;
        this.users = users;
        this.schedule = schedule;
        this.audit = audit;
        this.overrides = overrides;
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw ApiException.badRequest("INVALID_RANGE", "Neplatné datumové rozmezí");
        }
        if (from.plusDays(184).isBefore(to)) {
            throw ApiException.badRequest("RANGE_TOO_LARGE", "Rozsah je příliš velký (max půl roku)");
        }
    }

    /** All lesson occurrences in the range with occupancy + the current user's own signup status. */
    @Transactional(readOnly = true)
    public List<ShiftSlotDto> openSlots(LocalDate from, LocalDate to) {
        validateRange(from, to);
        String me = SecurityUtils.currentUserId();

        // Index signups by program+date for the range.
        Map<String, List<ShiftSignup>> byKey = new HashMap<>();
        for (ShiftSignup s : signups.findInRange(from, to)) {
            byKey.computeIfAbsent(key(s.getProgramId(), s.getLessonDate()), k -> new ArrayList<>()).add(s);
        }
        Map<String, String> trainerNames = new HashMap<>();
        Map<String, List<ShiftSlotDto.ShiftNoteDto>> noteMap = notes.inRange(from, to);

        List<ShiftSlotDto> slots = new ArrayList<>();
        for (Program p : programs.findInternallyVisibleWithLocation()) {
            LocalTime start = parseTime(p.getTime());
            String startStr = start == null ? null : start.format(HHMM);
            String endStr = (start != null && p.getDurationMin() != null)
                    ? start.plusMinutes(p.getDurationMin()).format(HHMM) : null;

            for (LocalDate date : schedule.occurrenceDates(p, from, to)) {
                List<ShiftSignup> here = byKey.getOrDefault(key(p.getId(), date), List.of());
                int approved = 0, pending = 0;
                String mySignupId = null, myStatus = null;
                List<ShiftSlotDto.ShiftSignupTrainerDto> people = new ArrayList<>();
                for (ShiftSignup s : here) {
                    if (s.getKind() == ShiftKind.TRAINER) {
                        if (s.getStatus() == ShiftStatus.APPROVED) approved++;
                        else if (s.getStatus() == ShiftStatus.PENDING) pending++;
                    }
                    if (s.getTrainerId().equals(me) && s.getStatus() != ShiftStatus.CANCELLED
                            && s.getStatus() != ShiftStatus.REJECTED) {
                        mySignupId = s.getId();
                        myStatus = s.getStatus().name();
                    }
                    if (s.getStatus() == ShiftStatus.APPROVED || s.getStatus() == ShiftStatus.PENDING) {
                        String name = trainerNames.computeIfAbsent(s.getTrainerId(),
                                id -> users.findById(id).map(User::getName).orElse("—"));
                        people.add(new ShiftSlotDto.ShiftSignupTrainerDto(
                                s.getId(), s.getTrainerId(), name, s.getStatus().name(), s.getKind().name()));
                    }
                }
                slots.add(new ShiftSlotDto(
                        p.getId(), p.getName(), p.getType().name().toLowerCase(), date,
                        startStr, endStr,
                        p.getLocation() == null ? null : p.getLocation().getName(),
                        p.getTrainersNeeded(), approved, pending, mySignupId, myStatus, people,
                        noteMap.getOrDefault(key(p.getId(), date), List.of())));
            }
        }

        // One-off lessons/events (prd §7.4) are offered as shift slots too, so trainers can sign
        // up for ad-hoc sessions. Keyed by the override id so signups don't collide with recurring
        // program occurrences on the same date.
        Map<String, Program> programCache = new HashMap<>();
        for (LessonOverride o : overrides.findInRange(from, to)) {
            if (o.getType() != LessonOverrideType.ONE_OFF || o.getDate() == null) {
                continue;
            }
            // Admin-only one-off events are never offered as shift slots to trainers.
            if (o.isAdminOnly() && !SecurityUtils.isPrivileged()) {
                continue;
            }
            String slotKey = "override:" + o.getId();
            String name;
            String type = "one_off";
            int trainersNeeded = o.getTrainersNeeded() != null && o.getTrainersNeeded() > 0
                    ? o.getTrainersNeeded() : 1;
            String locationName = null;
            if (o.getProgramId() != null) {
                Program p = programCache.computeIfAbsent(o.getProgramId(),
                        id -> programs.findByIdWithLocation(id).orElse(null));
                if (p != null) {
                    name = p.getName();
                    type = p.getType().name().toLowerCase();
                    if (o.getTrainersNeeded() == null || o.getTrainersNeeded() <= 0) {
                        trainersNeeded = p.getTrainersNeeded();
                    }
                    locationName = p.getLocation() == null ? null : p.getLocation().getName();
                } else {
                    name = o.getTitle() != null ? o.getTitle() : "Jednorázová akce";
                }
            } else {
                name = o.getTitle() != null ? o.getTitle() : "Jednorázová akce";
            }

            LocalTime start = parseTime(o.getTime());
            String startStr = start == null ? null : start.format(HHMM);
            String endStr = (start != null && o.getDurationMin() != null)
                    ? start.plusMinutes(o.getDurationMin()).format(HHMM) : null;

            List<ShiftSignup> here = byKey.getOrDefault(key(slotKey, o.getDate()), List.of());
            int approved = 0, pending = 0;
            String mySignupId = null, myStatus = null;
            List<ShiftSlotDto.ShiftSignupTrainerDto> people = new ArrayList<>();
            for (ShiftSignup s : here) {
                if (s.getKind() == ShiftKind.TRAINER) {
                    if (s.getStatus() == ShiftStatus.APPROVED) approved++;
                    else if (s.getStatus() == ShiftStatus.PENDING) pending++;
                }
                if (s.getTrainerId().equals(me) && s.getStatus() != ShiftStatus.CANCELLED
                        && s.getStatus() != ShiftStatus.REJECTED) {
                    mySignupId = s.getId();
                    myStatus = s.getStatus().name();
                }
                if (s.getStatus() == ShiftStatus.APPROVED || s.getStatus() == ShiftStatus.PENDING) {
                    String tname = trainerNames.computeIfAbsent(s.getTrainerId(),
                            id -> users.findById(id).map(User::getName).orElse("—"));
                    people.add(new ShiftSlotDto.ShiftSignupTrainerDto(
                            s.getId(), s.getTrainerId(), tname, s.getStatus().name(), s.getKind().name()));
                }
            }
            slots.add(new ShiftSlotDto(
                    slotKey, name, type, o.getDate(),
                    startStr, endStr, locationName,
                    trainersNeeded, approved, pending, mySignupId, myStatus, people,
                    noteMap.getOrDefault(key(slotKey, o.getDate()), List.of())));
        }
        slots.sort(Comparator.comparing(ShiftSlotDto::date)
                .thenComparing(s -> s.startTime() == null ? "" : s.startTime()));
        return slots;
    }

    /** Only slots the current trainer is signed up for (PENDING or APPROVED). */
    @Transactional(readOnly = true)
    public List<ShiftSlotDto> mySlots(LocalDate from, LocalDate to) {
        return openSlots(from, to).stream().filter(s -> s.myStatus() != null).toList();
    }

    @Transactional
    public void signup(String programId, LocalDate date) {
        String me = SecurityUtils.currentUserId();

        if (programId != null && programId.startsWith("override:")) {
            // One-off lesson/event slot: validate the override exists on that date.
            String overrideId = programId.substring("override:".length());
            LessonOverride o = overrides.findById(overrideId)
                    .filter(x -> x.getType() == LessonOverrideType.ONE_OFF && date.equals(x.getDate()))
                    .orElseThrow(() -> ApiException.badRequest("INVALID_OCCURRENCE", "Jednorázová akce nenalezena"));
            // (o referenced only for validation.)
            java.util.Objects.requireNonNull(o);
        } else {
            Program p = programs.findById(programId)
                    .orElseThrow(() -> ApiException.badRequest("INVALID_PROGRAM", "Program nenalezen"));
            if (p.getStatus() == ProgramStatus.ARCHIVED) {
                throw ApiException.badRequest("PROGRAM_INACTIVE", "Program je archivovaný");
            }
            // The (program, date) must be a real occurrence of this program.
            if (schedule.occurrenceDates(p, date, date).isEmpty()) {
                throw ApiException.badRequest("INVALID_OCCURRENCE", "V tento den lekce neprobíhá");
            }
        }
        // The PR manager signs up to film the lesson: it doesn't take a trainer slot and needs no
        // approval (trainers just see who is coming), but still lands in their work report.
        boolean filming = SecurityUtils.hasRole("PR");
        if (filming) {
            // Filming is confirmed straight away (and paid), so it can only be planned ahead.
            if (date.isBefore(LocalDate.now(java.time.ZoneId.of("Europe/Prague")))) {
                throw ApiException.badRequest("PAST_LESSON", "Na lekci, která už proběhla, se přihlásit nelze");
            }
            workLogs.requireEditable(me, date);
        }
        ShiftKind kind = filming ? ShiftKind.FILMING : ShiftKind.TRAINER;
        ShiftStatus initial = filming ? ShiftStatus.APPROVED : ShiftStatus.PENDING;
        signups.findByProgramIdAndLessonDateAndTrainerId(programId, date, me).ifPresent(existing -> {
            if (existing.getStatus() == ShiftStatus.PENDING || existing.getStatus() == ShiftStatus.APPROVED) {
                throw ApiException.badRequest("ALREADY_SIGNED", "Na tuto hodinu už jsi přihlášený/á");
            }
            // Re-activate a previously cancelled/rejected signup.
            existing.setStatus(initial);
            existing.setKind(kind);
            signups.save(existing);
        });
        if (signups.findByProgramIdAndLessonDateAndTrainerId(programId, date, me)
                .filter(s -> s.getStatus() == initial).isEmpty()) {
            ShiftSignup s = new ShiftSignup();
            s.setProgramId(programId);
            s.setLessonDate(date);
            s.setTrainerId(me);
            s.setStatus(initial);
            s.setKind(kind);
            signups.save(s);
        }
        ShiftSignup saved = signups.findByProgramIdAndLessonDateAndTrainerId(programId, date, me).orElseThrow();
        if (filming) {
            workLogs.syncApprovedShift(saved);
        }
        audit.record(filming ? "shift.filming" : "shift.signup", "ShiftSignup", saved.getId(), programId + "@" + date);
    }

    @Transactional
    public void cancel(String signupId) {
        ShiftSignup s = signups.findById(signupId)
                .orElseThrow(() -> ApiException.notFound("Přihlášení nenalezeno"));
        if (!SecurityUtils.isPrivileged() && !s.getTrainerId().equals(SecurityUtils.currentUserId())) {
            throw ApiException.forbidden("FORBIDDEN", "Nemůžeš zrušit cizí přihlášení");
        }
        // A confirmed shift is part of the month's work report; don't change a locked month.
        if (s.getStatus() == ShiftStatus.APPROVED) {
            workLogs.requireEditable(s.getTrainerId(), s.getLessonDate());
        }
        s.setStatus(ShiftStatus.CANCELLED);
        signups.save(s);
        workLogs.removeForShift(s);
        audit.record("shift.cancel", "ShiftSignup", signupId);
    }

    // --- admin approval ---

    @Transactional(readOnly = true)
    public List<ShiftSlotDto.ShiftSignupTrainerDto> pending() {
        return signups.findAll().stream()
                .filter(s -> s.getStatus() == ShiftStatus.PENDING)
                .map(s -> new ShiftSlotDto.ShiftSignupTrainerDto(
                        s.getId(), s.getTrainerId(),
                        users.findById(s.getTrainerId()).map(User::getName).orElse("—"),
                        s.getStatus().name(), s.getKind().name()))
                .toList();
    }

    @Transactional
    public void decide(String signupId, boolean approve) {
        ShiftSignup s = signups.findById(signupId)
                .orElseThrow(() -> ApiException.notFound("Přihlášení nenalezeno"));
        workLogs.requireEditable(s.getTrainerId(), s.getLessonDate());
        if (approve) {
            long approved = signups.countByProgramIdAndLessonDateAndKindAndStatusIn(
                    s.getProgramId(), s.getLessonDate(), ShiftKind.TRAINER, List.of(ShiftStatus.APPROVED));
            int needed = neededTrainers(s.getProgramId());
            if (s.getKind() == ShiftKind.TRAINER && approved >= needed) {
                throw ApiException.badRequest("SLOT_FULL", "Hodina je již plně obsazená");
            }
            s.setStatus(ShiftStatus.APPROVED);
            signups.save(s);
            workLogs.syncApprovedShift(s);
        } else {
            s.setStatus(ShiftStatus.REJECTED);
            signups.save(s);
            workLogs.removeForShift(s);
        }
        audit.record(approve ? "shift.approve" : "shift.reject", "ShiftSignup", signupId);
    }

    /** How many trainers a slot needs — from the one-off override, or the program, default 1. */
    private int neededTrainers(String programId) {
        if (programId == null) {
            return 1;
        }
        if (programId.startsWith("override:")) {
            String overrideId = programId.substring("override:".length());
            LessonOverride o = overrides.findById(overrideId).orElse(null);
            if (o != null && o.getTrainersNeeded() != null && o.getTrainersNeeded() > 0) {
                return o.getTrainersNeeded();
            }
            // Fall back to the linked program's need, if the override references one.
            if (o != null && o.getProgramId() != null) {
                return programs.findById(o.getProgramId())
                        .map(Program::getTrainersNeeded).orElse(1);
            }
            return 1;
        }
        return programs.findById(programId).map(Program::getTrainersNeeded).orElse(1);
    }

    private static String key(String programId, LocalDate date) {
        return programId + "|" + date;
    }

    private LocalTime parseTime(String hhmm) {
        if (hhmm == null || hhmm.isBlank()) return null;
        try {
            return LocalTime.parse(hhmm.trim(), HHMM);
        } catch (Exception e) {
            return null;
        }
    }
}
