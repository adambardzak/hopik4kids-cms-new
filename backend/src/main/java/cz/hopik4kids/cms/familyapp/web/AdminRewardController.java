package cz.hopik4kids.cms.familyapp.web;

import com.fasterxml.jackson.databind.JsonNode;
import cz.hopik4kids.cms.familyapp.service.AdminRewardService;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.AdminRewardDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.AdminSponsorDto;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.CodesImportResult;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.RewardRequest;
import cz.hopik4kids.cms.familyapp.web.dto.AdminRewardDtos.SponsorRequest;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Admin "Odměny" and "Sponzoři" (docs/family-app.md §6). Owner/admin only; writes audited. */
@RestController
@RequestMapping("/admin/api/family-app")
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
public class AdminRewardController {

    private final AdminRewardService service;

    public AdminRewardController(AdminRewardService service) {
        this.service = service;
    }

    // --- sponsors ---

    @GetMapping("/sponsors")
    public PageResponse<AdminSponsorDto> sponsors() {
        return PageResponse.ofAll(service.sponsors());
    }

    @GetMapping("/sponsors/{id}")
    public AdminSponsorDto sponsor(@PathVariable String id) {
        return service.sponsor(id);
    }

    @PostMapping("/sponsors")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminSponsorDto createSponsor(@RequestBody SponsorRequest req) {
        return service.saveSponsor(null, req);
    }

    @PutMapping("/sponsors/{id}")
    public AdminSponsorDto updateSponsor(@PathVariable String id, @RequestBody SponsorRequest req) {
        return service.saveSponsor(id, req);
    }

    @DeleteMapping("/sponsors/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSponsor(@PathVariable String id) {
        service.deleteSponsor(id);
    }

    // --- rewards ---

    @GetMapping("/rewards")
    public PageResponse<AdminRewardDto> rewards(@RequestParam(required = false) String status) {
        return PageResponse.ofAll(service.rewards(status));
    }

    @GetMapping("/rewards/{id}")
    public AdminRewardDto reward(@PathVariable String id) {
        return service.reward(id);
    }

    @PostMapping("/rewards")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminRewardDto createReward(@RequestBody RewardRequest req) {
        return service.saveReward(null, req);
    }

    @PutMapping("/rewards/{id}")
    public AdminRewardDto updateReward(@PathVariable String id, @RequestBody RewardRequest req) {
        return service.saveReward(id, req);
    }

    @DeleteMapping("/rewards/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReward(@PathVariable String id) {
        service.deleteReward(id);
    }

    /** CSV upload (multipart field {@code file}). */
    @PostMapping(value = "/rewards/{id}/codes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CodesImportResult importCsv(@PathVariable String id, @RequestParam("file") MultipartFile file) throws IOException {
        if (file.getSize() > 2_000_000) {
            throw ApiException.badRequest("FILE_TOO_LARGE", "Soubor s kódy může mít nejvýš 2 MB");
        }
        return service.importCodes(id, AdminRewardService.parseCsv(new String(file.getBytes(), StandardCharsets.UTF_8)));
    }

    /** JSON: {@code ["A1","B2"]} or {@code {"codes":["A1","B2"]}}. */
    @PostMapping(value = "/rewards/{id}/codes", consumes = MediaType.APPLICATION_JSON_VALUE)
    public CodesImportResult importJson(@PathVariable String id, @RequestBody JsonNode body) {
        JsonNode arr = body != null && body.isObject() ? body.get("codes") : body;
        if (arr == null || !arr.isArray()) {
            throw ApiException.badRequest("NO_CODES", "Pošli pole kódů");
        }
        List<String> codes = new ArrayList<>();
        arr.forEach(n -> codes.add(n.isTextual() ? n.asText() : null));
        return service.importCodes(id, codes);
    }
}
