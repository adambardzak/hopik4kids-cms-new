package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.AdminChallengeService;
import cz.hopik4kids.cms.familyapp.web.dto.AdminChallengeDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminChallengeRequest;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admin "Výzvy" (docs/family-app.md §6). Owner/admin only; writes audited. */
@RestController
@RequestMapping("/admin/api/family-app/challenges")
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
public class AdminChallengeController {

    private final AdminChallengeService service;

    public AdminChallengeController(AdminChallengeService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<AdminChallengeDto> list(@RequestParam(required = false) String status) {
        return PageResponse.ofAll(service.list(status));
    }

    @GetMapping("/{id}")
    public AdminChallengeDto get(@PathVariable String id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminChallengeDto create(@RequestBody AdminChallengeRequest req) {
        return service.create(req);
    }

    @PutMapping("/{id}")
    public AdminChallengeDto update(@PathVariable String id, @RequestBody AdminChallengeRequest req) {
        return service.update(id, req);
    }

    @PostMapping("/{id}/publish")
    public AdminChallengeDto publish(@PathVariable String id) {
        return service.publish(id);
    }

    @PostMapping("/{id}/archive")
    public AdminChallengeDto archive(@PathVariable String id) {
        return service.archive(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        service.delete(id);
    }
}
