package cz.hopik4kids.cms.scheduling.service;

import cz.hopik4kids.cms.core.domain.Program;
import cz.hopik4kids.cms.core.repository.ProgramRepository;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.registrations.domain.Registration;
import cz.hopik4kids.cms.registrations.repository.RegistrationRepository;
import cz.hopik4kids.cms.scheduling.domain.ChildNote;
import cz.hopik4kids.cms.scheduling.domain.LessonLog;
import cz.hopik4kids.cms.scheduling.domain.LessonOverride;
import cz.hopik4kids.cms.scheduling.domain.LessonOverrideType;
import cz.hopik4kids.cms.scheduling.domain.ShiftKind;
import cz.hopik4kids.cms.scheduling.domain.ShiftStatus;
import cz.hopik4kids.cms.scheduling.repository.ChildNoteRepository;
import cz.hopik4kids.cms.scheduling.repository.LessonLogRepository;
import cz.hopik4kids.cms.scheduling.repository.LessonOverrideRepository;
import cz.hopik4kids.cms.scheduling.repository.ShiftSignupRepository;
import cz.hopik4kids.cms.usersrbac.domain.User;
import cz.hopik4kids.cms.usersrbac.repository.UserRepository;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Lesson records (what we did, what worked) and individual notes about children, so knowledge
 * survives trainers rotating between kindergartens. Trainers only see programs they are assigned
 * to (or a lesson they have an approved shift on); owner/admin see everything.
 */
@Service
public class LessonLogService {

    private static final Set<String> CATEGORIES = Set.of("STRENGTH", "WEAKNESS", "INTEREST", "BEHAVIOR", "OTHER");
    private static final int MAX_TEXT = 4000;

    public record ProgramDto(String id, String name, String type) {}

    public record LessonSummaryDto(LocalDate date, boolean hasLog, String topic, int stars, int notes) {}

    public record ChildRowDto(String childId, String name, boolean star, int noteCount, int starTotal) {}

    public record LessonDto(String programId, String programName, LocalDate date, String topic, String summary,
                            String worked, String notWorked, String authorName, Instant updatedAt,
                            List<ChildRowDto> children) {}

    public record LogRequest(String topic, String summary, String worked, String notWorked) {}

    public record NoteDto(String id, String kind, String category, String text, String authorName,
                          String programName, LocalDate lessonDate, Instant createdAt, boolean mine) {}

    public record ChildHistoryDto(String childId, String name, int starTotal, List<NoteDto> notes) {}

    public record NoteRequest(String childId, String programId, LocalDate date, String category, String text) {}

    private final LessonLogRepository logs;
    private final ChildNoteRepository childNotes;
    private final ProgramRepository programs;
    private final RegistrationRepository registrations;
    private final ShiftSignupRepository shiftSignups;
    private final LessonOverrideRepository overrides;
    private final ScheduleService schedule;
    private final UserRepository users;
    private final AuditService audit;

    public LessonLogService(LessonLogRepository logs, ChildNoteRepository childNotes, ProgramRepository programs,
                            RegistrationRepository registrations, ShiftSignupRepository shiftSignups,
                            LessonOverrideRepository overrides, ScheduleService schedule, UserRepository users,
                            AuditService audit) {
        this.logs = logs;
        this.childNotes = childNotes;
        this.programs = programs;
        this.registrations = registrations;
        this.shiftSignups = shiftSignups;
        this.overrides = overrides;
        this.schedule = schedule;
        this.users = users;
        this.audit = audit;
    }

    // --- access ---

    private boolean assigned(String programId) {
        String me = SecurityUtils.currentUserId();
        return me != null && programs.isTrainerAssigned(programId, me);
    }

    /** Program-wide (lesson list): owner/admin or an assigned trainer. */
    private void requireProgram(String programId) {
        if (!SecurityUtils.isPrivileged() && !assigned(programId)) {
            throw ApiException.forbidden("NOT_ASSIGNED", "Nemáš přístup k tomuto programu");
        }
    }

    /** One lesson: also an approved substitute on that very date. */
    private void requireLesson(String programId, LocalDate date) {
        if (SecurityUtils.isPrivileged() || assigned(programId)) {
            return;
        }
        String me = SecurityUtils.currentUserId();
        if (me != null && date != null && shiftSignups.findByProgramIdAndLessonDateAndTrainerId(programId, date, me)
                .filter(s -> s.getStatus() == ShiftStatus.APPROVED && s.getKind() == ShiftKind.TRAINER)
                .isPresent()) {
            return;
        }
        throw ApiException.forbidden("NOT_ASSIGNED", "Nemáš přístup k tomuto programu");
    }

    /** A child's whole history: owner/admin, or a trainer assigned to a program the child is active in. */
    private void requireChild(String childId) {
        if (SecurityUtils.isPrivileged()) {
            return;
        }
        String me = SecurityUtils.currentUserId();
        List<String> mine = me == null ? List.of()
                : programs.findByTrainer(me).stream().map(Program::getId).toList();
        if (mine.isEmpty() || !registrations.existsActiveChildInPrograms(childId, mine)) {
            throw ApiException.forbidden("NOT_ASSIGNED", "K tomuto dítěti nemáš přístup");
        }
    }

    private String userName(String id, Map<String, String> cache) {
        if (id == null) return null;
        return cache.computeIfAbsent(id, i -> users.findById(i).map(User::getName).orElse("—"));
    }

    // --- lessons ---

    @Transactional(readOnly = true)
    public List<ProgramDto> myPrograms() {
        List<Program> list = SecurityUtils.isPrivileged()
                ? programs.findInternallyVisibleWithLocation()
                : programs.findByTrainer(SecurityUtils.currentUserId());
        return list.stream()
                .sorted(Comparator.comparing(Program::getName, String.CASE_INSENSITIVE_ORDER))
                .map(p -> new ProgramDto(p.getId(), p.getName(), p.getType().name().toLowerCase()))
                .toList();
    }

    /** Held lessons (today and earlier), newest first, each with whether a record exists. */
    @Transactional(readOnly = true)
    public List<LessonSummaryDto> lessons(String programId) {
        requireProgram(programId);
        Program p = programs.findById(programId).orElseThrow(() -> ApiException.notFound("Program nenalezen"));
        LocalDate today = LocalDate.now(ZoneId.of("Europe/Prague"));
        LocalDate from = p.getValidFrom() != null ? p.getValidFrom() : today.minusDays(180);
        LocalDate to = p.getValidTo() != null && p.getValidTo().isBefore(today) ? p.getValidTo() : today;

        Set<LocalDate> dates = new TreeSet<>();
        if (!from.isAfter(to)) {
            dates.addAll(schedule.occurrenceDates(p, from, to));
        }
        List<LessonOverride> ov = overrides.findByProgramId(programId);
        for (LessonOverride o : ov) {
            if ((o.getType() == LessonOverrideType.CANCELLED || o.getType() == LessonOverrideType.MOVED)
                    && o.getOriginalDate() != null) {
                dates.remove(o.getOriginalDate());
            }
        }
        for (LessonOverride o : ov) {
            if (o.getType() != LessonOverrideType.CANCELLED && o.getDate() != null && !o.getDate().isAfter(today)) {
                dates.add(o.getDate());
            }
        }
        Map<LocalDate, LessonLog> logByDate = new HashMap<>();
        for (LessonLog l : logs.findByProgramId(programId)) {
            logByDate.put(l.getLessonDate(), l);
            dates.add(l.getLessonDate()); // a record on an unusual day stays reachable
        }
        Map<LocalDate, int[]> counts = new HashMap<>(); // [stars, notes]
        for (ChildNote n : childNotes.findByProgram(programId)) {
            if (n.getLessonDate() == null) continue;
            int[] c = counts.computeIfAbsent(n.getLessonDate(), k -> new int[2]);
            c["STAR".equals(n.getKind()) ? 0 : 1]++;
            dates.add(n.getLessonDate());
        }
        List<LessonSummaryDto> out = new ArrayList<>();
        for (LocalDate d : dates) {
            LessonLog l = logByDate.get(d);
            int[] c = counts.getOrDefault(d, new int[2]);
            out.add(new LessonSummaryDto(d, l != null, l == null ? null : l.getTopic(), c[0], c[1]));
        }
        out.sort(Comparator.comparing(LessonSummaryDto::date).reversed());
        return out;
    }

    @Transactional(readOnly = true)
    public LessonDto lesson(String programId, LocalDate date) {
        requireLesson(programId, date);
        Program p = programs.findById(programId).orElseThrow(() -> ApiException.notFound("Program nenalezen"));
        LessonLog l = logs.findByProgramIdAndLessonDate(programId, date).orElse(null);

        List<Registration> regs = registrations.findActiveWithChildByProgram(programId);
        List<String> childIds = regs.stream().map(r -> r.getChild().getId()).toList();
        Map<String, Integer> noteCount = new HashMap<>();
        Map<String, Integer> starTotal = new HashMap<>();
        java.util.Set<String> starredToday = new java.util.HashSet<>();
        if (!childIds.isEmpty()) {
            for (ChildNote n : childNotes.findByChildIds(childIds)) {
                if ("STAR".equals(n.getKind())) {
                    starTotal.merge(n.getChildId(), 1, Integer::sum);
                    if (programId.equals(n.getProgramId()) && date.equals(n.getLessonDate())) {
                        starredToday.add(n.getChildId());
                    }
                } else {
                    noteCount.merge(n.getChildId(), 1, Integer::sum);
                }
            }
        }
        List<ChildRowDto> children = new ArrayList<>();
        for (Registration r : regs) {
            String id = r.getChild().getId();
            children.add(new ChildRowDto(id, r.getChild().getFullName(), starredToday.contains(id),
                    noteCount.getOrDefault(id, 0), starTotal.getOrDefault(id, 0)));
        }
        Map<String, String> names = new HashMap<>();
        return new LessonDto(programId, p.getName(), date,
                l == null ? null : l.getTopic(), l == null ? null : l.getSummary(),
                l == null ? null : l.getWorked(), l == null ? null : l.getNotWorked(),
                l == null ? null : userName(l.getAuthorId(), names),
                l == null ? null : l.getUpdatedAt(), children);
    }

    @Transactional
    public void saveLesson(String programId, LocalDate date, LogRequest req) {
        requireLesson(programId, date);
        if (date.isAfter(LocalDate.now(ZoneId.of("Europe/Prague")))) {
            throw ApiException.badRequest("FUTURE_LESSON", "Záznam jde psát až po lekci");
        }
        programs.findById(programId).orElseThrow(() -> ApiException.notFound("Program nenalezen"));
        LessonLog l = logs.findByProgramIdAndLessonDate(programId, date).orElseGet(() -> {
            LessonLog n = new LessonLog();
            n.setProgramId(programId);
            n.setLessonDate(date);
            return n;
        });
        l.setTopic(clean(req.topic(), 200));
        l.setSummary(clean(req.summary(), MAX_TEXT));
        l.setWorked(clean(req.worked(), MAX_TEXT));
        l.setNotWorked(clean(req.notWorked(), MAX_TEXT));
        l.setAuthorId(SecurityUtils.currentUserId());
        logs.save(l);
        audit.record("lesson-log.save", "Program", programId, "{\"date\":\"" + date + "\"}");
    }

    // --- children ---

    @Transactional(readOnly = true)
    public ChildHistoryDto child(String childId) {
        requireChild(childId);
        var first = registrations.findActiveWithChildByChild(childId);
        String name = first.isEmpty() ? "—" : first.get(0).getChild().getFullName();
        Map<String, String> names = new HashMap<>();
        Map<String, String> programNames = new HashMap<>();
        String me = SecurityUtils.currentUserId();
        int stars = 0;
        List<NoteDto> notes = new ArrayList<>();
        for (ChildNote n : childNotes.findByChild(childId)) {
            if ("STAR".equals(n.getKind())) {
                stars++;
                continue;
            }
            String prog = n.getProgramId() == null ? null : programNames.computeIfAbsent(n.getProgramId(),
                    id -> programs.findById(id).map(Program::getName).orElse(null));
            notes.add(new NoteDto(n.getId(), n.getKind(), n.getCategory(), n.getText(),
                    userName(n.getAuthorId(), names), prog, n.getLessonDate(), n.getCreatedAt(),
                    n.getAuthorId() != null && n.getAuthorId().equals(me)));
        }
        return new ChildHistoryDto(childId, name, stars, notes);
    }

    @Transactional
    public void addNote(NoteRequest req) {
        if (req.childId() == null || req.childId().isBlank()) {
            throw ApiException.badRequest("INVALID_CHILD", "Chybí dítě");
        }
        requireChild(req.childId());
        String text = clean(req.text(), MAX_TEXT);
        if (text == null) {
            throw ApiException.badRequest("EMPTY_NOTE", "Poznámka je prázdná");
        }
        String category = req.category() == null ? "OTHER" : req.category().trim().toUpperCase();
        if (!CATEGORIES.contains(category)) {
            throw ApiException.badRequest("INVALID_CATEGORY", "Neplatná kategorie");
        }
        ChildNote n = new ChildNote();
        n.setChildId(req.childId());
        n.setKind("NOTE");
        n.setCategory(category);
        n.setText(text);
        if (req.programId() != null && !req.programId().isBlank()) {
            requireLesson(req.programId(), req.date());
            n.setProgramId(req.programId());
            n.setLessonDate(req.date());
        }
        n.setAuthorId(SecurityUtils.currentUserId());
        childNotes.save(n);
        audit.record("child-note.add", "Child", req.childId());
    }

    @Transactional
    public void deleteNote(String noteId) {
        ChildNote n = childNotes.findById(noteId).orElseThrow(() -> ApiException.notFound("Poznámka nenalezena"));
        requireChild(n.getChildId());
        if (!SecurityUtils.isPrivileged() && !SecurityUtils.currentUserId().equals(n.getAuthorId())) {
            throw ApiException.forbidden("FORBIDDEN", "Cizí poznámku smazat nejde");
        }
        childNotes.delete(n);
        audit.record("child-note.delete", "Child", n.getChildId());
    }

    /** Toggles the praise star of a child for one lesson. Returns the new state. */
    @Transactional
    public boolean toggleStar(String childId, String programId, LocalDate date) {
        requireLesson(programId, date);
        requireChild(childId);
        var existing = childNotes.findStar(childId, programId, date);
        if (existing.isPresent()) {
            childNotes.delete(existing.get());
            return false;
        }
        ChildNote n = new ChildNote();
        n.setChildId(childId);
        n.setProgramId(programId);
        n.setLessonDate(date);
        n.setKind("STAR");
        n.setAuthorId(SecurityUtils.currentUserId());
        childNotes.save(n);
        return true;
    }

    private static String clean(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        if (t.length() > max) {
            throw ApiException.badRequest("TEXT_TOO_LONG", "Text je příliš dlouhý (max " + max + " znaků)");
        }
        return t;
    }
}
