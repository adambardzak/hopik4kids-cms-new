package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.ActivityService;
import cz.hopik4kids.cms.familyapp.service.ChallengeService;
import cz.hopik4kids.cms.familyapp.service.PointsService;
import cz.hopik4kids.cms.familyapp.service.Profiles;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.ProfileRef;
import cz.hopik4kids.cms.familyapp.web.dto.ChallengeDto;
import cz.hopik4kids.cms.familyapp.web.dto.ChallengeProgressDto;
import cz.hopik4kids.cms.familyapp.web.dto.DailyActivityRequest;
import cz.hopik4kids.cms.familyapp.web.dto.LedgerEntryDto;
import cz.hopik4kids.cms.familyapp.web.dto.PointsSummaryDto;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Challenges, activity upload and points per profile (docs/family-app.md §5, docs/app-v2.md §4). */
@RestController
@RequestMapping("/app/api")
public class FamilyChallengeController {

    private final ChallengeService challenges;
    private final ActivityService activity;
    private final PointsService points;
    private final Profiles profiles;

    public FamilyChallengeController(ChallengeService challenges, ActivityService activity, PointsService points,
                                     Profiles profiles) {
        this.profiles = profiles;
        this.challenges = challenges;
        this.activity = activity;
        this.points = points;
    }

    @GetMapping("/challenges")
    public List<ChallengeDto> listActive(@AuthenticationPrincipal FamilyPrincipal p,
                                         @RequestParam(required = false) String profileId) {
        return challenges.listActive(p, profileId);
    }

    @GetMapping("/challenges/{id}")
    public ChallengeDto get(@PathVariable String id) {
        return challenges.get(id);
    }

    @GetMapping("/challenges/{id}/progress")
    public ChallengeProgressDto progress(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                                         @RequestParam(required = false) String profileId) {
        return challenges.progress(p, id, profileId);
    }

    @PostMapping("/challenges/{id}/complete")
    public ChallengeProgressDto complete(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                                         @RequestBody(required = false) ProfileRef req) {
        return challenges.completeManual(p, id, req == null ? null : req.profileId());
    }

    @PostMapping("/activity")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upload(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody List<DailyActivityRequest> days) {
        activity.upload(p, days);
    }

    /** A household without any profile yet has nothing: zeros. */
    @GetMapping("/points")
    public PointsSummaryDto summary(@AuthenticationPrincipal FamilyPrincipal p,
                                    @RequestParam(required = false) String profileId) {
        return profiles.find(p, profileId).map(x -> points.summary(x.getId()))
                .orElseGet(() -> new PointsSummaryDto(0, 0, 0, points.dailyCap()));
    }

    @GetMapping("/points/ledger")
    public List<LedgerEntryDto> ledger(@AuthenticationPrincipal FamilyPrincipal p,
                                       @RequestParam(required = false) String profileId) {
        return profiles.find(p, profileId).map(x -> points.ledger(x.getId(), x.getFamilyId())).orElse(List.of());
    }
}
