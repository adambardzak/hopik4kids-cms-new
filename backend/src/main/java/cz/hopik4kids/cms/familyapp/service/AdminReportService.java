package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.ContentReport;
import cz.hopik4kids.cms.familyapp.domain.ReportStatus;
import cz.hopik4kids.cms.familyapp.domain.Workout;
import cz.hopik4kids.cms.familyapp.domain.WorkoutPhoto;
import cz.hopik4kids.cms.familyapp.repository.ContentReportRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutPhotoRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutRepository;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminReportRow;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.EnumParser;
import cz.hopik4kids.cms.kernel.web.SecurityUtils;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Admin "Nahlášený obsah" (docs/app-v2.md §5): the queue of OPEN reports, oldest first. "Odstranit" hides the
 * reported photo, or the whole workout (soft delete with XP recalculation) when no photo was reported; the
 * author is not notified. "V pořádku" dismisses. Other open reports of the same content close with it.
 */
@Service
public class AdminReportService {

    private final ContentReportRepository reports;
    private final WorkoutRepository workouts;
    private final WorkoutPhotoRepository photos;
    private final WorkoutService workoutService;
    private final AdminWorkoutService adminWorkouts;
    private final AuditService audit;

    public AdminReportService(ContentReportRepository reports, WorkoutRepository workouts, WorkoutPhotoRepository photos,
                              WorkoutService workoutService, AdminWorkoutService adminWorkouts,
                              AuditService audit) {
        this.reports = reports;
        this.workouts = workouts;
        this.photos = photos;
        this.workoutService = workoutService;
        this.adminWorkouts = adminWorkouts;
        this.audit = audit;
    }

    /** {@code status} open (default), removed, dismissed or all. */
    @Transactional(readOnly = true)
    public List<AdminReportRow> list(String status) {
        List<ContentReport> rows = "all".equalsIgnoreCase(status) ? reports.findAllByOrderByCreatedAtDesc()
                : reports.findByStatusOrderByCreatedAtAsc(status == null || status.isBlank() ? ReportStatus.OPEN
                : EnumParser.parse(ReportStatus.class, status, "status"));
        return rows.stream().map(r -> adminWorkouts.reportRow(r, workouts.findById(r.getWorkoutId()).orElse(null)))
                .toList();
    }

    @Transactional
    public AdminReportRow remove(String id) {
        ContentReport r = open(id);
        Workout w = workouts.findById(r.getWorkoutId()).orElseThrow(() -> ApiException.notFound("Trénink nenalezen"));
        workoutService.lockHousehold(w.getFamilyId());
        Instant now = Instant.now();
        String admin = SecurityUtils.currentUserId();
        if (r.getPhotoId() != null) {
            WorkoutPhoto photo = photos.findById(r.getPhotoId()).orElse(null);
            if (photo != null && photo.getRemovedAt() == null) {
                photo.setRemovedAt(now);
                photo.setRemovedBy(admin);
                photos.saveAndFlush(photo);
            }
        } else {
            workoutService.softDelete(w, now);
        }
        for (ContentReport other : reports.findByWorkoutIdOrderByCreatedAtDesc(w.getId())) {
            boolean same = r.getPhotoId() == null || r.getPhotoId().equals(other.getPhotoId());
            if (other.getStatus() == ReportStatus.OPEN && same) {
                close(other, ReportStatus.REMOVED, admin, now);
            }
        }
        audit.record("familyapp.report.remove", "ContentReport", id,
                "{\"workoutId\":\"" + w.getId() + "\",\"photo\":" + (r.getPhotoId() != null) + "}");
        return adminWorkouts.reportRow(reports.findById(id).orElseThrow(), w);
    }

    @Transactional
    public AdminReportRow dismiss(String id) {
        ContentReport r = open(id);
        close(r, ReportStatus.DISMISSED, SecurityUtils.currentUserId(), Instant.now());
        audit.record("familyapp.report.dismiss", "ContentReport", id);
        return adminWorkouts.reportRow(r, workouts.findById(r.getWorkoutId()).orElse(null));
    }

    private ContentReport open(String id) {
        ContentReport r = reports.lockById(id).orElseThrow(() -> ApiException.notFound("Nahlášení nenalezeno"));
        if (r.getStatus() != ReportStatus.OPEN) {
            throw ApiException.conflict("REPORT_RESOLVED", "Nahlášení už je vyřízené");
        }
        return r;
    }

    private void close(ContentReport r, ReportStatus status, String admin, Instant now) {
        r.setStatus(status);
        r.setResolvedBy(admin);
        r.setResolvedAt(now);
        reports.saveAndFlush(r);
    }
}
