package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.CrewNames;
import cz.hopik4kids.cms.familyapp.service.CrewService;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.CodeRequest;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.CreateRequest;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.Crew;
import cz.hopik4kids.cms.familyapp.web.dto.CrewDtos.CrewPreview;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.ProfileRef;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Crews ("parta", docs/family-app.md §4.11). Members are profiles (docs/app-v2.md): up to 5 crews per profile;
 * {@code profileId} picks whose crews, missing = v1 fallback ({@link cz.hopik4kids.cms.familyapp.service.Profiles}).
 * Households without a profile in the crew get 404.
 */
@RestController
@RequestMapping("/app/api/crews")
public class FamilyCrewController {

    private final CrewService crews;

    public FamilyCrewController(CrewService crews) {
        this.crews = crews;
    }

    /** All my crews, the most recently joined last. */
    @GetMapping
    public List<Crew> list(@AuthenticationPrincipal FamilyPrincipal p,
                           @RequestParam(required = false) String profileId) {
        return crews.list(p, profileId);
    }

    @GetMapping("/names")
    public List<String> names() {
        return CrewNames.ALL;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Crew create(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody CreateRequest req) {
        return crews.create(p, req == null ? null : req.profileId(), req == null ? null : req.name());
    }

    @GetMapping("/preview")
    public CrewPreview preview(@AuthenticationPrincipal FamilyPrincipal p, @RequestParam(required = false) String code) {
        return crews.preview(p, code);
    }

    @PostMapping("/join")
    public Crew join(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody CodeRequest req) {
        return crews.join(p, req == null ? null : req.profileId(), req == null ? null : req.code());
    }

    @PostMapping("/{id}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                      @RequestBody(required = false) ProfileRef req) {
        crews.leave(p, id, req == null ? null : req.profileId());
    }

    @DeleteMapping("/{id}/members/{profileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                             @PathVariable String profileId) {
        crews.removeMember(p, id, profileId);
    }

    @PostMapping("/{id}/invite-code")
    public Crew rotateCode(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id) {
        return crews.rotateCode(p, id);
    }
}
