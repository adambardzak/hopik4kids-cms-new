package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.AdminFamilyAppService;
import cz.hopik4kids.cms.familyapp.web.dto.AdminClassDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminClassRequest;
import cz.hopik4kids.cms.familyapp.web.dto.AdminKindergartenDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminKindergartenRequest;
import cz.hopik4kids.cms.kernel.web.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admin "Školky a třídy" for the family app (docs/family-app.md §6). Owner/admin only; writes audited. */
@RestController
@RequestMapping("/admin/api/family-app")
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
public class AdminFamilyAppController {

    private final AdminFamilyAppService service;

    public AdminFamilyAppController(AdminFamilyAppService service) {
        this.service = service;
    }

    @GetMapping("/kindergartens")
    public PageResponse<AdminKindergartenDto> kindergartens() {
        return PageResponse.ofAll(service.kindergartens());
    }

    @PutMapping("/kindergartens/{id}")
    public AdminKindergartenDto updateKindergarten(@PathVariable String id, @RequestBody AdminKindergartenRequest req) {
        return service.updateKindergarten(id, req);
    }

    @GetMapping("/kindergartens/{id}/classes")
    public PageResponse<AdminClassDto> classes(@PathVariable String id) {
        return PageResponse.ofAll(service.classes(id));
    }

    @PostMapping("/kindergartens/{id}/classes")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminClassDto createClass(@PathVariable String id, @RequestBody AdminClassRequest req) {
        return service.createClass(id, req);
    }

    @PutMapping("/classes/{id}")
    public AdminClassDto updateClass(@PathVariable String id, @RequestBody AdminClassRequest req) {
        return service.updateClass(id, req);
    }

    @DeleteMapping("/classes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteClass(@PathVariable String id) {
        service.deleteClass(id);
    }
}
