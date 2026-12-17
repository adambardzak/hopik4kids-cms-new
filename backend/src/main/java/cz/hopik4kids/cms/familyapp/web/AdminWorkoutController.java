package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.AdminReportService;
import cz.hopik4kids.cms.familyapp.service.AdminWardrobeService;
import cz.hopik4kids.cms.familyapp.service.AdminWardrobeService.Item;
import cz.hopik4kids.cms.familyapp.service.AdminWardrobeService.ItemRequest;
import cz.hopik4kids.cms.familyapp.service.AdminWorkoutService;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminReportRow;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminWorkoutDetail;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.AdminWorkoutRow;
import cz.hopik4kids.cms.kernel.web.PageResponse;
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
import java.util.List;

/** Admin "Tréninky", "Nahlášený obsah" and "Šatník" (docs/app-v2.md §5). Owner/admin only; writes audited. */
@RestController
@RequestMapping("/admin/api/family-app")
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
public class AdminWorkoutController {

    private final AdminWorkoutService workouts;
    private final AdminReportService reports;
    private final AdminWardrobeService wardrobe;

    public AdminWorkoutController(AdminWorkoutService workouts, AdminReportService reports,
                                  AdminWardrobeService wardrobe) {
        this.workouts = workouts;
        this.reports = reports;
        this.wardrobe = wardrobe;
    }

    @GetMapping("/workouts")
    public PageResponse<AdminWorkoutRow> list(@RequestParam(required = false) String type,
                                              @RequestParam(required = false) String source,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                              @RequestParam(required = false) Boolean deleted,
                                              @RequestParam(required = false) Integer page,
                                              @RequestParam(required = false) Integer pageSize) {
        return workouts.list(type, source, from, to, deleted, page, pageSize);
    }

    @GetMapping("/workouts/{id}")
    public AdminWorkoutDetail detail(@PathVariable String id) {
        return workouts.detail(id);
    }

    @DeleteMapping("/workouts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        workouts.delete(id);
    }

    @GetMapping("/reports")
    public PageResponse<AdminReportRow> reports(@RequestParam(required = false) String status) {
        return PageResponse.ofAll(reports.list(status));
    }

    @PostMapping("/reports/{id}/remove")
    public AdminReportRow remove(@PathVariable String id) {
        return reports.remove(id);
    }

    @PostMapping("/reports/{id}/dismiss")
    public AdminReportRow dismiss(@PathVariable String id) {
        return reports.dismiss(id);
    }

    @GetMapping("/wardrobe")
    public List<Item> wardrobe() {
        return wardrobe.list();
    }

    @PostMapping("/wardrobe")
    @ResponseStatus(HttpStatus.CREATED)
    public Item create(@RequestBody ItemRequest req) {
        return wardrobe.create(req);
    }

    @PutMapping("/wardrobe/{id}")
    public Item update(@PathVariable String id, @RequestBody ItemRequest req) {
        return wardrobe.update(id, req);
    }
}
