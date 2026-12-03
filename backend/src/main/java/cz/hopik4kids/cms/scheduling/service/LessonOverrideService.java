package cz.hopik4kids.cms.scheduling.service;

import cz.hopik4kids.cms.core.repository.ProgramRepository;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.scheduling.domain.LessonOverride;
import cz.hopik4kids.cms.scheduling.domain.LessonOverrideType;
import cz.hopik4kids.cms.scheduling.domain.ShiftSignup;
import cz.hopik4kids.cms.scheduling.domain.ShiftStatus;
import cz.hopik4kids.cms.scheduling.repository.LessonOverrideRepository;
import cz.hopik4kids.cms.scheduling.repository.ShiftSignupRepository;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/** CRUD for schedule overrides: cancel/move a recurring lesson, add a one-off (prd §7.4). */
@Service
public class LessonOverrideService {

    private final LessonOverrideRepository overrides;
    private final ProgramRepository programs;
    private final AuditService audit;
    private final ShiftSignupRepository signups;
    private final WorkLogService workLogs;

    public LessonOverrideService(LessonOverrideRepository overrides, ProgramRepository programs, AuditService audit,
                                 ShiftSignupRepository signups, WorkLogService workLogs) {
        this.overrides = overrides;
        this.programs = programs;
        this.audit = audit;
        this.signups = signups;
        this.workLogs = workLogs;
    }

    /** Cancel a single recurring occurrence (holiday/closure). */
    @Transactional
    public String cancel(String programId, LocalDate originalDate, String note) {
        requireProgram(programId);
        if (originalDate == null) {
            throw ApiException.badRequest("MISSING_DATE", "Chybí datum termínu");
        }
        LessonOverride o = new LessonOverride();
        o.setType(LessonOverrideType.CANCELLED);
        o.setProgramId(programId);
        o.setOriginalDate(originalDate);
        o.setNote(note);
        o = overrides.save(o);
        dropShifts(programId, originalDate);
        audit.record("shift.cancelLesson", "LessonOverride", o.getId());
        return o.getId();
    }

    /** The lesson does not happen: cancel trainers' signups for it and remove the work-log rows they created. */
    private void dropShifts(String programId, LocalDate date) {
        for (ShiftSignup s : signups.findByProgramIdAndLessonDate(programId, date)) {
            if (s.getStatus() == ShiftStatus.CANCELLED || s.getStatus() == ShiftStatus.REJECTED) {
                continue;
            }
            s.setStatus(ShiftStatus.CANCELLED);
            signups.save(s);
            workLogs.removeForShift(s);
        }
    }

    /** Move a recurring occurrence to a new date/time (and optionally venue). */
    @Transactional
    public String move(String programId, LocalDate originalDate, LocalDate newDate, String newTime,
                       Integer durationMin, String locationId, String note) {
        requireProgram(programId);
        if (originalDate == null || newDate == null || newTime == null || newTime.isBlank()) {
            throw ApiException.badRequest("MISSING_FIELDS", "Vyplň původní i nový termín a čas");
        }
        LessonOverride o = new LessonOverride();
        o.setType(LessonOverrideType.MOVED);
        o.setProgramId(programId);
        o.setOriginalDate(originalDate);
        o.setDate(newDate);
        o.setTime(newTime);
        o.setDurationMin(durationMin);
        o.setLocationId(locationId);
        o.setNote(note);
        o = overrides.save(o);
        audit.record("shift.moveLesson", "LessonOverride", o.getId());
        return o.getId();
    }

    /** Add a one-off lesson/event (optionally tied to a program as a substitute). */
    @Transactional
    public String oneOff(String programId, String title, LocalDate date, String time,
                         Integer durationMin, String locationId, String note,
                         Integer trainersNeeded, boolean adminOnly) {
        if (date == null || time == null || time.isBlank()) {
            throw ApiException.badRequest("MISSING_FIELDS", "Vyplň datum a čas");
        }
        if ((programId == null || programId.isBlank()) && (title == null || title.isBlank())) {
            throw ApiException.badRequest("MISSING_TITLE", "Vyplň program nebo název akce");
        }
        if (programId != null && !programId.isBlank()) {
            requireProgram(programId);
        }
        LessonOverride o = new LessonOverride();
        o.setType(LessonOverrideType.ONE_OFF);
        o.setProgramId(programId != null && !programId.isBlank() ? programId : null);
        o.setTitle(title);
        o.setDate(date);
        o.setTime(time);
        o.setDurationMin(durationMin);
        o.setLocationId(locationId);
        o.setNote(note);
        o.setTrainersNeeded(trainersNeeded != null && trainersNeeded > 0 ? trainersNeeded : null);
        o.setAdminOnly(adminOnly);
        o = overrides.save(o);
        audit.record("shift.oneOff", "LessonOverride", o.getId());
        return o.getId();
    }

    /** Remove an override (e.g. un-cancel a lesson, delete a one-off). */
    @Transactional
    public void delete(String id) {
        LessonOverride o = overrides.findById(id)
                .orElseThrow(() -> ApiException.notFound("Úprava termínu nenalezena"));
        overrides.delete(o);
        audit.record("shift.deleteOverride", "LessonOverride", id);
    }

    /** Dates of this program's lessons that are cancelled (e.g. a kindergarten cannot that day), ascending. */
    @Transactional(readOnly = true)
    public List<LocalDate> skippedDates(String programId) {
        requireProgram(programId);
        return overrides.findByProgramId(programId).stream()
                .filter(o -> o.getType() == LessonOverrideType.CANCELLED && o.getOriginalDate() != null)
                .map(LessonOverride::getOriginalDate)
                .distinct()
                .sorted()
                .toList();
    }

    /**
     * Makes the program's cancelled lessons exactly {@code dates}: cancels the missing ones (which also drops
     * trainers' signups for them) and restores the ones no longer listed. Used by "plan the terms" in the
     * program form.
     */
    @Transactional
    public void setSkippedDates(String programId, List<LocalDate> dates) {
        requireProgram(programId);
        java.util.Set<LocalDate> wanted = new java.util.HashSet<>(dates == null ? List.of() : dates);
        if (wanted.size() > 400) {
            throw ApiException.badRequest("TOO_MANY_DATES", "Příliš mnoho termínů");
        }
        java.util.Set<LocalDate> existing = new java.util.HashSet<>();
        for (LessonOverride o : overrides.findByProgramId(programId)) {
            if (o.getType() != LessonOverrideType.CANCELLED || o.getOriginalDate() == null) {
                continue;
            }
            if (wanted.contains(o.getOriginalDate()) && existing.add(o.getOriginalDate())) {
                continue; // already cancelled
            }
            overrides.delete(o); // no longer wanted (or a duplicate)
            audit.record("shift.deleteOverride", "LessonOverride", o.getId());
        }
        for (LocalDate d : wanted) {
            if (!existing.contains(d)) {
                cancel(programId, d, null);
            }
        }
    }

    private void requireProgram(String programId) {
        if (programId == null || !programs.existsById(programId)) {
            throw ApiException.badRequest("INVALID_PROGRAM", "Program nenalezen");
        }
    }
}
