package cz.hopik4kids.cms.registrations.web;

import cz.hopik4kids.cms.kernel.web.PageResponse;
import cz.hopik4kids.cms.registrations.service.BulkEmailService;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Bulk email to a program's participants (prd §6A.3). Owner/admin only. */
@RestController
@RequestMapping("/admin/api/bulk-email")
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
public class BulkEmailController {

    private final BulkEmailService service;

    public BulkEmailController(BulkEmailService service) {
        this.service = service;
    }

    /** Preview recipients (distinct parent emails) for the given programs; none = everyone. */
    @GetMapping("/recipients")
    public PageResponse<String> recipients(@RequestParam(required = false) List<String> program) {
        return PageResponse.ofAll(service.recipients(program));
    }

    /** {@code programs} empty/missing = every parent with an active registration. */
    public record SendRequest(List<String> programs, @NotBlank String subject, @NotBlank String body, String testTo) {
    }

    @PostMapping
    public BulkEmailService.SendResult send(@RequestBody SendRequest req) {
        return service.send(req.programs(), req.subject(), req.body(), req.testTo());
    }
}
