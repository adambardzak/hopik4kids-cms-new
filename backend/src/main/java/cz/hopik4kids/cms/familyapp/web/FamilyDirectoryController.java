package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.FamilyDirectoryService;
import cz.hopik4kids.cms.familyapp.web.dto.KindergartenClassDto;
import cz.hopik4kids.cms.familyapp.web.dto.KindergartenDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Kindergartens and classes offered in the app. Collections are plain arrays (docs/family-app.md §5). */
@RestController
@RequestMapping("/app/api/kindergartens")
public class FamilyDirectoryController {

    private final FamilyDirectoryService directory;

    public FamilyDirectoryController(FamilyDirectoryService directory) {
        this.directory = directory;
    }

    @GetMapping
    public List<KindergartenDto> kindergartens() {
        return directory.kindergartens();
    }

    @GetMapping("/{id}/classes")
    public List<KindergartenClassDto> classes(@PathVariable String id) {
        return directory.classes(id);
    }
}
