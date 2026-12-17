package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.SchoolDirectoryService;
import cz.hopik4kids.cms.familyapp.web.dto.CityDto;
import cz.hopik4kids.cms.familyapp.web.dto.SchoolDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** City → school pick when adding a child (docs/family-app.md §5). Collections are plain arrays. */
@RestController
@RequestMapping("/app/api")
public class FamilyDirectoryController {

    private final SchoolDirectoryService directory;

    public FamilyDirectoryController(SchoolDirectoryService directory) {
        this.directory = directory;
    }

    @GetMapping("/cities")
    public List<CityDto> cities(@RequestParam(required = false) String q) {
        return directory.cities(q);
    }

    @GetMapping("/schools")
    public List<SchoolDto> schools(@RequestParam(required = false) String cityId) {
        return directory.schools(cityId);
    }
}
