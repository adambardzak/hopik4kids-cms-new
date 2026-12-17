package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.ContentReport;
import cz.hopik4kids.cms.familyapp.domain.ReportReason;
import cz.hopik4kids.cms.familyapp.domain.Workout;
import cz.hopik4kids.cms.familyapp.repository.ContentReportRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutPhotoRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.ReportRequest;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/** {@code POST /app/api/reports} (docs/app-v2.md §1): inappropriate workout or photo → the admin queue. */
@Service
public class ReportService {

    static final int NOTE_MAX = 500;

    private final ContentReportRepository reports;
    private final WorkoutPhotoRepository photos;
    private final WorkoutService workouts;

    public ReportService(ContentReportRepository reports, WorkoutPhotoRepository photos, WorkoutService workouts) {
        this.reports = reports;
        this.photos = photos;
        this.workouts = workouts;
    }

    /** Only what the reader can see (404 otherwise); the author is never told. */
    @Transactional
    public void report(FamilyPrincipal p, ReportRequest req) {
        if (req == null || req.workoutId() == null) {
            throw ApiException.badRequest("VALIDATION_ERROR", "Chybí data");
        }
        ReportReason reason;
        try {
            reason = ReportReason.valueOf((req.reason() == null ? "" : req.reason().trim()).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_REASON", "Vyberte prosím důvod nahlášení");
        }
        String note = req.note() == null ? null : req.note().trim();
        if (note != null && note.length() > NOTE_MAX) {
            throw ApiException.badRequest("INVALID_NOTE", "Poznámka může mít nejvýš " + NOTE_MAX + " znaků");
        }
        Workout w = workouts.visible(p, req.workoutId());
        String photoId = req.photoId() == null || req.photoId().isBlank() ? null : req.photoId().trim();
        if (photoId != null) {
            photos.findByIdAndWorkoutId(photoId, w.getId()).filter(x -> x.getRemovedAt() == null)
                    .orElseThrow(() -> ApiException.notFound("Fotka nenalezena"));
        }
        ContentReport r = new ContentReport();
        r.setWorkoutId(w.getId());
        r.setPhotoId(photoId);
        r.setReportedByParentId(p.parentId());
        r.setReason(reason);
        r.setNote(note == null || note.isEmpty() ? null : note);
        reports.save(r);
    }
}
