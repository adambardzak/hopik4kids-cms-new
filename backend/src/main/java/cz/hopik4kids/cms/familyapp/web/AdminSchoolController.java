package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.AdminSchoolService;
import cz.hopik4kids.cms.familyapp.web.dto.AdminSchoolDtos.SchoolRow;
import cz.hopik4kids.cms.familyapp.web.dto.AdminSchoolDtos.Summary;
import cz.hopik4kids.cms.familyapp.web.dto.SchoolImportDto;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.kernel.web.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/** Admin "Školy" for the family app (docs/family-app.md §6, §11). Owner/admin only; imports audited. */
@RestController
@RequestMapping("/admin/api/family-app/schools")
@PreAuthorize("hasAnyRole('OWNER','ADMIN')")
public class AdminSchoolController {

    private final AdminSchoolService service;

    public AdminSchoolController(AdminSchoolService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    public Summary summary() {
        return service.summary();
    }

    @GetMapping
    public PageResponse<SchoolRow> search(@RequestParam(required = false) String q,
                                          @RequestParam(required = false) Integer page,
                                          @RequestParam(required = false) Integer pageSize) {
        return service.search(q, page, pageSize);
    }

    /** Starts the register download in the background (202); 409 when an import is already running. */
    @PostMapping("/import")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SchoolImportDto startImport() {
        return service.startRegisterImport();
    }

    /** Multipart {@code file} (CSV from isv.gov.cz/rssz, "Místa výuky") + {@code kind} kindergarten|primary. */
    @PostMapping(value = "/import/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SchoolImportDto upload(@RequestParam("file") MultipartFile file, @RequestParam("kind") String kind) {
        try {
            return service.importUpload(kind, file.getBytes());
        } catch (IOException e) {
            throw ApiException.badRequest("UNREADABLE_FILE", "Soubor nejde přečíst");
        }
    }
}
