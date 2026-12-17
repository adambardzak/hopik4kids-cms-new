package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.AdminCrewService;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.AdminCrewDetail;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.AdminCrewRow;
import cz.hopik4kids.cms.kernel.web.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admin "Party" (docs/family-app.md §6). Owner/admin only; writes audited. */
@RestController
@RequestMapping("/admin/api/family-app/crews")
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
public class AdminCrewController {

    private final AdminCrewService service;

    public AdminCrewController(AdminCrewService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<AdminCrewRow> list() {
        return PageResponse.ofAll(service.list());
    }

    @GetMapping("/{id}")
    public AdminCrewDetail detail(@PathVariable String id) {
        return service.detail(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        service.delete(id);
    }

    @DeleteMapping("/{id}/members/{profileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@PathVariable String id, @PathVariable String profileId) {
        service.removeMember(id, profileId);
    }
}
