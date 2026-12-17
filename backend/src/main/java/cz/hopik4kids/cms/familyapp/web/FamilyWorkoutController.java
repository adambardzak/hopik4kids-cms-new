package cz.hopik4kids.cms.familyapp.web;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.ReportService;
import cz.hopik4kids.cms.familyapp.service.WorkoutService;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.ProfileRef;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.ImportRequest;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.ImportResult;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.NewWorkoutRequest;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Photo;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.ReportRequest;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Workout;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.WorkoutPage;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;

/** Workouts, the crews' feed, reactions and reports (docs/app-v2.md §4). */
@RestController
@RequestMapping("/app/api")
public class FamilyWorkoutController {

    private final WorkoutService workouts;
    private final ReportService reports;

    public FamilyWorkoutController(WorkoutService workouts, ReportService reports) {
        this.workouts = workouts;
        this.reports = reports;
    }

    @PostMapping("/workouts/import")
    public ImportResult importBatch(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody ImportRequest req) {
        return workouts.importBatch(p, req);
    }

    @PostMapping("/workouts")
    @ResponseStatus(HttpStatus.CREATED)
    public Workout record(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody NewWorkoutRequest req) {
        return workouts.record(p, req);
    }

    @GetMapping("/workouts")
    public WorkoutPage mine(@AuthenticationPrincipal FamilyPrincipal p,
                            @RequestParam(required = false) String profileId,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant before) {
        return workouts.mine(p, profileId, before);
    }

    @GetMapping("/feed")
    public WorkoutPage feed(@AuthenticationPrincipal FamilyPrincipal p,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant before) {
        return workouts.feed(p, before);
    }

    @GetMapping("/workouts/{id}")
    public Workout get(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id) {
        return workouts.get(p, id);
    }

    @PatchMapping("/workouts/{id}")
    public Workout patch(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                         @RequestBody JsonNode body) {
        return workouts.patch(p, id, body);
    }

    @DeleteMapping("/workouts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id) {
        workouts.delete(p, id);
    }

    @PostMapping("/workouts/{id}/photos")
    @ResponseStatus(HttpStatus.CREATED)
    public Photo addPhoto(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                          @RequestPart("file") MultipartFile file) {
        return workouts.addPhoto(p, id, file);
    }

    @DeleteMapping("/workouts/{id}/photos/{photoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePhoto(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                            @PathVariable String photoId) {
        workouts.deletePhoto(p, id, photoId);
    }

    @PutMapping("/workouts/{id}/reactions/{kind}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void react(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id, @PathVariable String kind,
                      @RequestBody(required = false) ProfileRef req) {
        workouts.react(p, id, kind, req == null ? null : req.profileId(), true);
    }

    @DeleteMapping("/workouts/{id}/reactions/{kind}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unreact(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id, @PathVariable String kind,
                        @RequestParam(required = false) String profileId) {
        workouts.react(p, id, kind, profileId, false);
    }

    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody ReportRequest req) {
        reports.report(p, req);
    }
}
