package cz.hopik4kids.cms.scheduling.web;

import cz.hopik4kids.cms.kernel.web.PageResponse;
import cz.hopik4kids.cms.scheduling.service.LessonLogService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/** Lesson records and notes about children. Owner/admin/trainer (trainers scoped to their programs). */
@RestController
@RequestMapping("/admin/api/lesson-logs")
@PreAuthorize("hasAnyRole('OWNER','ADMIN','TRAINER')")
public class LessonLogController {

    private final LessonLogService service;

    public LessonLogController(LessonLogService service) {
        this.service = service;
    }

    @GetMapping("/programs")
    public PageResponse<LessonLogService.ProgramDto> programs() {
        return PageResponse.ofAll(service.myPrograms());
    }

    @GetMapping("/lessons")
    public PageResponse<LessonLogService.LessonSummaryDto> lessons(@RequestParam String program) {
        return PageResponse.ofAll(service.lessons(program));
    }

    @GetMapping
    public LessonLogService.LessonDto lesson(
            @RequestParam String program,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.lesson(program, date);
    }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(
            @RequestParam String program,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody LessonLogService.LogRequest req) {
        service.saveLesson(program, date, req);
    }

    @GetMapping("/children/{childId}")
    public LessonLogService.ChildHistoryDto child(@PathVariable String childId) {
        return service.child(childId);
    }

    @PostMapping("/notes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addNote(@RequestBody LessonLogService.NoteRequest req) {
        service.addNote(req);
    }

    @DeleteMapping("/notes/{noteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteNote(@PathVariable String noteId) {
        service.deleteNote(noteId);
    }

    public record StarRequest(String childId, String program, LocalDate date) {}

    @PostMapping("/star")
    public Map<String, Boolean> star(@RequestBody StarRequest req) {
        return Map.of("star", service.toggleStar(req.childId(), req.program(), req.date()));
    }
}
