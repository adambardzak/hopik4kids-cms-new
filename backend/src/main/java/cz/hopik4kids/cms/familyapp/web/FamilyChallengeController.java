package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.ActivityService;
import cz.hopik4kids.cms.familyapp.service.ChallengeService;
import cz.hopik4kids.cms.familyapp.service.PointsService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Challenges, activity upload and points for the family app (docs/family-app.md §5). */
@RestController
@RequestMapping("/app/api")
public class FamilyChallengeController {

    private final ChallengeService challenges;
    private final ActivityService activity;
    private final PointsService points;

    public FamilyChallengeController(ChallengeService challenges, ActivityService activity, PointsService points) {
        this.challenges = challenges;
        this.activity = activity;
        this.points = points;
    }

    @GetMapping("/challenges")
    public List<ChallengeDto> listActive() {
        return challenges.listActive();
    }

    @GetMapping("/challenges/{id}")
    public ChallengeDto get(@PathVariable String id) {
        return challenges.get(id);
    }

    @GetMapping("/challenges/{id}/progress")
    public ChallengeProgressDto progress(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id) {
        return challenges.progress(p, id);
    }

    @PostMapping("/challenges/{id}/complete")
    public ChallengeProgressDto complete(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id) {
        return challenges.completeManual(p, id);
    }

    @PostMapping("/activity")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upload(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody List<DailyActivityRequest> days) {
        activity.upload(p, days);
    }

    @GetMapping("/points")
    public PointsSummaryDto summary(@AuthenticationPrincipal FamilyPrincipal p) {
        return points.summary(p.familyId());
    }

    @GetMapping("/points/ledger")
    public List<LedgerEntryDto> ledger(@AuthenticationPrincipal FamilyPrincipal p) {
        return points.ledger(p.familyId());
    }
}
