package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.FamilyAppStatsService;
import cz.hopik4kids.cms.familyapp.web.dto.FamilyAppStatsDto;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/** Admin "Přehled" for the family app (docs/family-app.md §6). Owner/admin. */
@RestController
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
public class AdminFamilyAppStatsController {

    private final FamilyAppStatsService stats;

    public AdminFamilyAppStatsController(FamilyAppStatsService stats) {
        this.stats = stats;
    }

    @GetMapping("/admin/api/family-app/stats")
    public FamilyAppStatsDto stats() {
        return stats.stats(Instant.now());
    }
}
