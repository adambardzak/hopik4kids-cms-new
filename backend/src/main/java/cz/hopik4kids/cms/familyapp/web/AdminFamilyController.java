package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.AdminFamilyService;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.AdjustRequest;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.FamilyDetail;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.FamilyRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.LedgerRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.PremiumRequest;
import cz.hopik4kids.cms.familyapp.web.dto.AdminFamilyDtos.SubscriptionInfo;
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

/** Admin "Rodiny" (docs/family-app.md §6). Owner/admin only (e-mails are personal data); writes audited. */
@RestController
@RequestMapping("/admin/api/family-app/families")
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
public class AdminFamilyController {

    private final AdminFamilyService service;

    public AdminFamilyController(AdminFamilyService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<FamilyRow> search(@RequestParam(required = false) String email,
                                          @RequestParam(required = false) Integer page,
                                          @RequestParam(required = false) Integer pageSize) {
        return service.search(email, page, pageSize);
    }

    @GetMapping("/{id}")
    public FamilyDetail detail(@PathVariable String id) {
        return service.detail(id);
    }

    @PostMapping("/{id}/points")
    @ResponseStatus(HttpStatus.CREATED)
    public LedgerRow adjust(@PathVariable String id, @RequestBody AdjustRequest req) {
        return service.adjust(id, req.profileId(), req.delta(), req.note());
    }

    /** Free access until a date ({@code until: null} revokes it), docs/family-app.md §10. */
    @PutMapping("/{id}/premium")
    public SubscriptionInfo setPremium(@PathVariable String id, @RequestBody PremiumRequest req) {
        return service.setPremium(id, req.until(), req.note());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        service.delete(id);
    }
}
