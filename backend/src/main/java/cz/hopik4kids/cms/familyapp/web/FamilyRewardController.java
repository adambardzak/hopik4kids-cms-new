package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.RewardService;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.ProfileRef;
import cz.hopik4kids.cms.familyapp.web.dto.RedemptionDto;
import cz.hopik4kids.cms.familyapp.web.dto.RewardDto;
import cz.hopik4kids.cms.familyapp.web.dto.SponsorDto;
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

/** Rewards, redemptions and sponsors for the family app (docs/family-app.md §5). */
@RestController
@RequestMapping("/app/api")
public class FamilyRewardController {

    private final RewardService rewards;

    public FamilyRewardController(RewardService rewards) {
        this.rewards = rewards;
    }

    @GetMapping("/rewards")
    public List<RewardDto> list() {
        return rewards.list();
    }

    @GetMapping("/rewards/{id}")
    public RewardDto get(@PathVariable String id) {
        return rewards.get(id);
    }

    @PostMapping("/rewards/{id}/redeem")
    @ResponseStatus(HttpStatus.CREATED)
    public RedemptionDto redeem(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                                @RequestBody(required = false) ProfileRef req) {
        return rewards.redeem(p, id, req == null ? null : req.profileId());
    }

    @GetMapping("/redemptions")
    public List<RedemptionDto> redemptions(@AuthenticationPrincipal FamilyPrincipal p,
                                           @RequestParam(required = false) String profileId) {
        return rewards.redemptions(p, profileId);
    }

    @GetMapping("/sponsors/{id}")
    public SponsorDto sponsor(@PathVariable String id) {
        return rewards.sponsor(id);
    }
}
