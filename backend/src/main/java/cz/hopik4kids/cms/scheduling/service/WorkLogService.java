package cz.hopik4kids.cms.scheduling.service;

import cz.hopik4kids.cms.core.domain.Program;
import cz.hopik4kids.cms.core.repository.ProgramRepository;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.scheduling.domain.ShiftSignup;
import cz.hopik4kids.cms.scheduling.domain.ShiftStatus;
import cz.hopik4kids.cms.scheduling.domain.WorkLog;
import cz.hopik4kids.cms.scheduling.domain.WorkLogSource;
import cz.hopik4kids.cms.scheduling.domain.WorkLogStatus;
import cz.hopik4kids.cms.scheduling.domain.LessonOverride;
import cz.hopik4kids.cms.scheduling.repository.LessonOverrideRepository;
import cz.hopik4kids.cms.scheduling.repository.ShiftSignupRepository;
import cz.hopik4kids.cms.scheduling.repository.WorkLogRepository;
import cz.hopik4kids.cms.scheduling.repository.WorkReportRepository;
import cz.hopik4kids.cms.scheduling.domain.WorkReport;
import cz.hopik4kids.cms.scheduling.domain.WorkReportStatus;
import cz.hopik4kids.cms.scheduling.web.dto.WorkLogDto;
import cz.hopik4kids.cms.scheduling.web.dto.WorkLogRequest;
import cz.hopik4kids.cms.scheduling.web.dto.WorkLogSummaryDto;
import cz.hopik4kids.cms.usersrbac.domain.User;
import cz.hopik4kids.cms.usersrbac.repository.UserRepository;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Timesheets for part-time staff (prd todo #3). Trainers record hours (PENDING), admins approve.
 * Entries can be seeded from approved shift signups (source = SHIFT), then edited/confirmed.
 */
@Service
public class WorkLogService {

    private final WorkLogRepository logs;
    private final ShiftSignupRepository signups;
    private final ProgramRepository programs;
    private final UserRepository users;
    private final AuditService audit;
    private final LessonOverrideRepository overrides;
    private final WorkReportRepository reports;

    public WorkLogService(WorkLogRepository logs, ShiftSignupRepository signups,
                          ProgramRepository programs, UserRepository users, AuditService audit,
                          LessonOverrideRepository overrides, WorkReportRepository reports) {
        this.overrides = overrides;
        this.reports = reports;
        this.logs = logs;
        this.signups = signups;
        this.programs = programs;
        this.users = users;
        this.audit = audit;
    }

    // --- listing ---

    /** Trainer sees only their own entries; privileged roles see everyone's. */
    @Transactional(readOnly = true)
    public List<WorkLogDto> list(LocalDate from, LocalDate to) {
        List<WorkLog> rows;
        if (SecurityUtils.isPrivileged()) {
            rows = (from != null && to != null)
                    ? logs.findByWorkDateBetweenOrderByWorkDateDesc(from, to)
                    : logs.findAllByOrderByWorkDateDesc();
        } else {
            String me = SecurityUtils.currentUserId();
            rows = (from != null && to != null)
                    ? logs.findByTrainerIdAndWorkDateBetweenOrderByWorkDateDesc(me, from, to)
                    : logs.findByTrainerIdOrderByWorkDateDesc(me);
        }
        return rows.stream().map(this::toDto).toList();
    }

    /** Aggregate approved/pending hours per trainer for a period (admin overview + export). */
    @Transactional(readOnly = true)
    public List<WorkLogSummaryDto> summary(LocalDate from, LocalDate to) {
        List<WorkLog> rows = (from != null && to != null)
                ? logs.findByWorkDateBetweenOrderByWorkDateDesc(from, to)
                : logs.findAllByOrderByWorkDateDesc();

        Map<String, BigDecimal> approved = new HashMap<>();
        Map<String, BigDecimal> pending = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (WorkLog w : rows) {
            counts.merge(w.getTrainerId(), 1, Integer::sum);
            if (w.getStatus() == WorkLogStatus.APPROVED) {
                approved.merge(w.getTrainerId(), w.getHours(), BigDecimal::add);
            } else if (w.getStatus() == WorkLogStatus.PENDING) {
                pending.merge(w.getTrainerId(), w.getHours(), BigDecimal::add);
            }
        }
        List<WorkLogSummaryDto> out = new ArrayList<>();
        for (String trainerId : counts.keySet()) {
            out.add(new WorkLogSummaryDto(
                    trainerId,
                    users.findById(trainerId).map(User::getName).orElse("—"),
                    approved.getOrDefault(trainerId, BigDecimal.ZERO),
                    pending.getOrDefault(trainerId, BigDecimal.ZERO),
                    counts.get(trainerId)));
        }
        out.sort(Comparator.comparing(WorkLogSummaryDto::trainerName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    // --- admin edits (trainers cannot change their own hours) ---

    /** Adds a row to a person's report (defaults to the caller) — e.g. a commission for a new kindergarten. */
    @Transactional
    public WorkLogDto create(WorkLogRequest req) {
        String owner = blankToNull(req.trainerId()) != null ? req.trainerId() : SecurityUtils.currentUserId();
        if (users.findById(owner).isEmpty()) {
            throw ApiException.badRequest("INVALID_USER", "Člen týmu nenalezen");
        }
        requireEditable(owner, req.workDate());
        WorkLog w = new WorkLog();
        w.setTrainerId(owner);
        w.setWorkDate(req.workDate());
        w.setHours(req.hours());
        w.setNote(req.note());
        w.setProgramId(blankToNull(req.programId()));
        w.setSource(WorkLogSource.MANUAL);
        w.setStatus(WorkLogStatus.APPROVED); // entered by an admin, nothing left to approve
        w = logs.save(w);
        audit.record("worklog.create", "WorkLog", w.getId(), owner + " " + req.workDate() + " " + req.hours() + "h");
        return toDto(w);
    }

    /**
     * Saves the caller's whole month at once (spreadsheet-style entry for owners who bill on a DPP):
     * the caller's manually entered rows of that month are replaced by {@code lines}. Rows that come
     * from confirmed shifts are left alone. Empty / zero-hour lines are ignored.
     */
    @Transactional
    public List<WorkLogDto> saveMonth(String period, List<WorkLogRequest> lines) {
        YearMonth ym;
        try {
            ym = YearMonth.parse(period);
        } catch (Exception e) {
            throw ApiException.badRequest("INVALID_PERIOD", "Neplatné období, očekávám RRRR-MM");
        }
        String me = SecurityUtils.currentUserId();
        requireEditable(me, ym.atDay(1));

        List<WorkLogRequest> keep = new ArrayList<>();
        for (WorkLogRequest l : lines) {
            if (l.hours() == null || l.hours().signum() <= 0) {
                continue;
            }
            if (l.workDate() == null || !YearMonth.from(l.workDate()).equals(ym)) {
                throw ApiException.badRequest("DATE_OUT_OF_MONTH", "Datum řádku není v měsíci " + period);
            }
            if (l.hours().compareTo(BigDecimal.valueOf(24)) > 0) {
                throw ApiException.badRequest("TOO_MANY_HOURS", "Za jeden řádek nelze zapsat víc než 24 hodin");
            }
            keep.add(l);
        }

        for (WorkLog old : logs.findByTrainerIdAndWorkDateBetweenOrderByWorkDateDesc(me, ym.atDay(1), ym.atEndOfMonth())) {
            if (old.getSource() == WorkLogSource.MANUAL) {
                logs.delete(old);
            }
        }
        logs.flush();
        List<WorkLogDto> saved = new ArrayList<>();
        for (WorkLogRequest l : keep) {
            WorkLog w = new WorkLog();
            w.setTrainerId(me);
            w.setWorkDate(l.workDate());
            w.setHours(l.hours());
            w.setNote(l.note());
            w.setProgramId(blankToNull(l.programId()));
            w.setSource(WorkLogSource.MANUAL);
            w.setStatus(WorkLogStatus.APPROVED);
            saved.add(toDto(logs.save(w)));
        }
        audit.record("worklog.saveMonth", "WorkLog", me, period + " " + keep.size() + " řádků");
        return saved;
    }

    @Transactional
    public WorkLogDto update(String id, WorkLogRequest req) {
        WorkLog w = mustAccess(id);
        // Entries (incl. ones auto-created from confirmed shifts) stay correctable until the
        // month's report is submitted/approved.
        requireEditable(w.getTrainerId(), w.getWorkDate());
        requireEditable(w.getTrainerId(), req.workDate());
        w.setWorkDate(req.workDate());
        w.setHours(req.hours());
        w.setNote(req.note());
        w.setProgramId(blankToNull(req.programId()));
        // Editing a rejected/approved entry as a trainer sends it back to pending.
        if (!SecurityUtils.isPrivileged()) {
            w.setStatus(WorkLogStatus.PENDING);
        }
        logs.save(w);
        audit.record("worklog.update", "WorkLog", id);
        return toDto(w);
    }

    @Transactional
    public void delete(String id) {
        WorkLog w = mustAccess(id);
        requireEditable(w.getTrainerId(), w.getWorkDate());
        logs.delete(w);
        audit.record("worklog.delete", "WorkLog", id);
    }

    // --- admin actions ---

    @Transactional
    public WorkLogDto setStatus(String id, String status) {
        WorkLog w = logs.findById(id)
                .orElseThrow(() -> ApiException.notFound("Výkaz nenalezen"));
        requireEditable(w.getTrainerId(), w.getWorkDate());
        WorkLogStatus st;
        try {
            st = WorkLogStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_STATUS", "Neplatný stav");
        }
        w.setStatus(st);
        logs.save(w);
        audit.record("worklog.status", "WorkLog", id, st.name());
        return toDto(w);
    }

    /**
     * Seed PENDING work-log entries from a trainer's approved shift signups in a period
     * (prd todo #3 "kombinace"). Hours derived from the program's lesson duration. Idempotent:
     * skips (trainer, program, date) that already has a SHIFT-sourced row.
     */
    @Transactional
    public int seedFromShifts(LocalDate from, LocalDate to) {
        String me = SecurityUtils.currentUserId();
        int created = 0;
        for (ShiftSignup s : signups.findByTrainerIdAndLessonDateGreaterThanEqualOrderByLessonDateAsc(me, from)) {
            if (s.getLessonDate().isAfter(to) || s.getStatus() != ShiftStatus.APPROVED
                    || isLocked(me, s.getLessonDate())) {
                continue;
            }
            if (logs.findByTrainerIdAndProgramIdAndWorkDateAndSource(
                    me, s.getProgramId(), s.getLessonDate(), WorkLogSource.SHIFT).isPresent()) {
                continue;
            }
            Program p = programs.findById(s.getProgramId()).orElse(null);
            BigDecimal hours = hoursOf(p);
            WorkLog w = new WorkLog();
            w.setTrainerId(me);
            w.setWorkDate(s.getLessonDate());
            w.setHours(hours);
            w.setProgramId(s.getProgramId());
            w.setNote(p != null ? p.getName() : null);
            w.setSource(WorkLogSource.SHIFT);
            w.setStatus(WorkLogStatus.PENDING);
            logs.save(w);
            created++;
        }
        if (created > 0) {
            audit.record("worklog.seed", "WorkLog", me, created + " z směn");
        }
        return created;
    }

    // --- automatic sync with confirmed shifts ---

    /** Confirmed shift -> approved work-log row (idempotent: one SHIFT row per trainer/program/date). */
    @Transactional
    public boolean syncApprovedShift(ShiftSignup s) {
        String pid = s.getProgramId();
        String logProgramId = pid != null && pid.startsWith("override:") ? null : pid;
        if (isApprovedMonth(s.getTrainerId(), s.getLessonDate())) {
            return false; // approved reports are frozen
        }
        if (logs.findByTrainerIdAndProgramIdAndWorkDateAndSource(
                s.getTrainerId(), logProgramId, s.getLessonDate(), WorkLogSource.SHIFT).isPresent()) {
            return false;
        }
        Program p = null;
        Integer durationOverride = null;
        String label = null;
        if (pid != null && pid.startsWith("override:")) {
            LessonOverride o = overrides.findById(pid.substring("override:".length())).orElse(null);
            if (o != null) {
                durationOverride = o.getDurationMin();
                label = o.getTitle();
                if (o.getProgramId() != null) {
                    p = programs.findById(o.getProgramId()).orElse(null);
                }
            }
        } else if (pid != null) {
            p = programs.findById(pid).orElse(null);
        }
        Integer minutes = durationOverride != null && durationOverride > 0 ? durationOverride
                : (p != null ? p.getDurationMin() : null);
        BigDecimal hours = roundedHours(minutes != null && minutes > 0 ? minutes : 60);
        WorkLog w = new WorkLog();
        w.setTrainerId(s.getTrainerId());
        w.setWorkDate(s.getLessonDate());
        w.setHours(hours);
        w.setProgramId(logProgramId);
        w.setNote(p != null ? p.getName() : label);
        w.setSource(WorkLogSource.SHIFT);
        w.setStatus(WorkLogStatus.APPROVED);
        logs.save(w);
        return true;
    }

    /** Shift cancelled/rejected -> drop its auto-created work-log row. */
    @Transactional
    public void removeForShift(ShiftSignup s) {
        if (isApprovedMonth(s.getTrainerId(), s.getLessonDate())) {
            return; // approved reports are frozen
        }
        String pid = s.getProgramId() != null && s.getProgramId().startsWith("override:") ? null : s.getProgramId();
        logs.findByTrainerIdAndProgramIdAndWorkDateAndSource(
                s.getTrainerId(), pid, s.getLessonDate(), WorkLogSource.SHIFT).ifPresent(logs::delete);
    }

    /** One-off: create work-log rows for every already-confirmed shift. */
    @Transactional
    public int backfillApprovedShifts() {
        int n = 0;
        for (ShiftSignup s : signups.findAll()) {
            if (s.getStatus() == ShiftStatus.APPROVED && syncApprovedShift(s)) n++;
        }
        audit.record("worklog.backfill", "WorkLog", "-", n + " ze směn");
        return n;
    }

    // --- helpers ---

    private java.util.Optional<WorkReportStatus> reportStatus(String userId, LocalDate date) {
        return reports.findByUserIdAndPeriod(userId, YearMonth.from(date).toString()).map(WorkReport::getStatus);
    }

    private boolean isApprovedMonth(String userId, LocalDate date) {
        return reportStatus(userId, date).filter(st -> st == WorkReportStatus.APPROVED).isPresent();
    }

    private boolean isLocked(String userId, LocalDate date) {
        return reportStatus(userId, date)
                .filter(st -> st == WorkReportStatus.APPROVED || st == WorkReportStatus.SUBMITTED)
                .isPresent();
    }

    /** Approved month: nobody edits (owner must return it first). Submitted: only owner/admin. */
    public void requireEditable(String userId, LocalDate date) {
        WorkReportStatus st = reportStatus(userId, date).orElse(null);
        if (st == WorkReportStatus.APPROVED) {
            throw ApiException.badRequest("MONTH_APPROVED",
                    "Výkaz za tento měsíc je už schválený. Pro opravu ho musí jednatel vrátit.");
        }
        if (st == WorkReportStatus.SUBMITTED && !SecurityUtils.isPrivileged()) {
            throw ApiException.badRequest("MONTH_SUBMITTED",
                    "Výkaz za tento měsíc je odeslaný ke schválení, úpravy už nejdou.");
        }
    }

    private WorkLog mustAccess(String id) {
        WorkLog w = logs.findById(id)
                .orElseThrow(() -> ApiException.notFound("Výkaz nenalezen"));
        if (!SecurityUtils.isPrivileged() && !w.getTrainerId().equals(SecurityUtils.currentUserId())) {
            throw ApiException.forbidden("FORBIDDEN", "Nemáš přístup k tomuto výkazu");
        }
        return w;
    }

    private static BigDecimal hoursOf(Program p) {
        int minutes = (p != null && p.getDurationMin() != null && p.getDurationMin() > 0)
                ? p.getDurationMin() : 60;
        return roundedHours(minutes);
    }

    /** Lesson length in whole hours, always rounded up (45 min -> 1 h, 90 min -> 2 h) — the basis for pay. */
    static BigDecimal roundedHours(int minutes) {
        return BigDecimal.valueOf((minutes + 59) / 60).setScale(2, RoundingMode.UNNECESSARY);
    }

    private WorkLogDto toDto(WorkLog w) {
        String trainerName = users.findById(w.getTrainerId()).map(User::getName).orElse("—");
        String programName = w.getProgramId() == null ? null
                : programs.findById(w.getProgramId()).map(Program::getName).orElse(null);
        return WorkLogDto.from(w, trainerName, programName);
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    // --- export (payroll) ---

    private static final String[] EXPORT_HEADERS = {
            "Datum", "Osoba", "Hodiny", "Program / poznámka", "Zdroj", "Stav"
    };

    @Transactional(readOnly = true)
    public byte[] exportCsv(LocalDate from, LocalDate to) {
        List<WorkLogDto> rows = list(from, to);
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(";", EXPORT_HEADERS)).append('\n');
        for (WorkLogDto r : rows) {
            String[] c = exportCells(r);
            for (int i = 0; i < c.length; i++) {
                if (i > 0) sb.append(';');
                sb.append(csvEscape(c[i]));
            }
            sb.append('\n');
        }
        // Trailing per-trainer summary.
        sb.append('\n').append("Souhrn;Osoba;Schváleno;Čeká;Záznamů\n");
        for (WorkLogSummaryDto s : summary(from, to)) {
            sb.append(';').append(csvEscape(s.trainerName())).append(';')
                    .append(s.approvedHours()).append(';')
                    .append(s.pendingHours()).append(';')
                    .append(s.entryCount()).append('\n');
        }
        return sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Transactional(readOnly = true)
    public byte[] exportXlsx(LocalDate from, LocalDate to) {
        try (org.apache.poi.ss.usermodel.Workbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {

            org.apache.poi.ss.usermodel.Sheet sheet = wb.createSheet("Výkazy");
            org.apache.poi.ss.usermodel.Row header = sheet.createRow(0);
            for (int i = 0; i < EXPORT_HEADERS.length; i++) {
                header.createCell(i).setCellValue(EXPORT_HEADERS[i]);
            }
            int r = 1;
            for (WorkLogDto row : list(from, to)) {
                org.apache.poi.ss.usermodel.Row xr = sheet.createRow(r++);
                String[] c = exportCells(row);
                for (int i = 0; i < c.length; i++) {
                    xr.createCell(i).setCellValue(c[i] == null ? "" : c[i]);
                }
            }
            for (int i = 0; i < EXPORT_HEADERS.length; i++) {
                sheet.autoSizeColumn(i);
            }

            org.apache.poi.ss.usermodel.Sheet sum = wb.createSheet("Souhrn");
            org.apache.poi.ss.usermodel.Row sh = sum.createRow(0);
            String[] sumHeaders = {"Osoba", "Schváleno (h)", "Čeká (h)", "Záznamů"};
            for (int i = 0; i < sumHeaders.length; i++) {
                sh.createCell(i).setCellValue(sumHeaders[i]);
            }
            int sr = 1;
            for (WorkLogSummaryDto s : summary(from, to)) {
                org.apache.poi.ss.usermodel.Row xr = sum.createRow(sr++);
                xr.createCell(0).setCellValue(s.trainerName());
                xr.createCell(1).setCellValue(s.approvedHours().doubleValue());
                xr.createCell(2).setCellValue(s.pendingHours().doubleValue());
                xr.createCell(3).setCellValue(s.entryCount());
            }
            for (int i = 0; i < sumHeaders.length; i++) {
                sum.autoSizeColumn(i);
            }

            wb.write(out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "EXPORT_ERROR", "Export selhal");
        }
    }

    private static String[] exportCells(WorkLogDto r) {
        String label = r.programName() != null ? r.programName()
                : (r.note() != null ? r.note() : "");
        return new String[]{
                r.workDate().toString(),
                r.trainerName(),
                r.hours().toPlainString(),
                label,
                "shift".equals(r.source()) ? "ze směny" : "ručně",
                statusCs(r.status())
        };
    }

    private static String statusCs(String status) {
        return switch (status) {
            case "approved" -> "Schváleno";
            case "rejected" -> "Zamítnuto";
            default -> "Čeká";
        };
    }

    private static String csvEscape(String value) {
        if (value == null) return "";
        if (value.contains(";") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
