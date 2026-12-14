package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.PickupService;
import cz.hopik4kids.cms.familyapp.web.dto.PickupDtos.PickupRow;
import cz.hopik4kids.cms.familyapp.web.dto.PickupDtos.ScanRequest;
import cz.hopik4kids.cms.kernel.web.PageResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** "Výdej odměn" (docs/family-app.md §6): owner, admin and trainer. Trainers see no parent e-mails. */
@RestController
@RequestMapping("/admin/api/family-app")
@PreAuthorize("hasAnyRole('OWNER','ADMIN','TRAINER')")
public class AdminPickupController {

    private final PickupService pickups;

    public AdminPickupController(PickupService pickups) {
        this.pickups = pickups;
    }

    @PostMapping("/pickups/scan")
    public PickupRow scan(@RequestBody ScanRequest req) {
        return pickups.scan(req.token(), req.code());
    }

    @PostMapping("/redemptions/{id}/hand-over")
    public PickupRow handOver(@PathVariable String id) {
        return pickups.handOver(id);
    }

    @GetMapping("/redemptions")
    public PageResponse<PickupRow> list(@RequestParam(required = false) String status,
                                        @RequestParam(required = false) String kindergartenId,
                                        @RequestParam(required = false) Integer page,
                                        @RequestParam(required = false) Integer pageSize) {
        return pickups.list(status, kindergartenId, page, pageSize);
    }
}
