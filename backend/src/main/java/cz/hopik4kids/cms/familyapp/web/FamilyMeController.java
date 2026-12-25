package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.FamilyAccountService;
import cz.hopik4kids.cms.familyapp.service.HouseholdService;
import cz.hopik4kids.cms.familyapp.service.PushTokenService;
import cz.hopik4kids.cms.familyapp.web.dto.ChildDto;
import cz.hopik4kids.cms.familyapp.web.dto.FamilyDto;
import cz.hopik4kids.cms.familyapp.web.dto.HouseholdDtos.Invite;
import cz.hopik4kids.cms.familyapp.web.dto.HouseholdDtos.JoinRequest;
import cz.hopik4kids.cms.familyapp.web.dto.LeaderboardOptInRequest;
import cz.hopik4kids.cms.familyapp.web.dto.MeDto;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.OutfitRequest;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.Profile;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.ProfileRequest;
import cz.hopik4kids.cms.familyapp.web.dto.ProfileDtos.Wardrobe;
import cz.hopik4kids.cms.familyapp.web.dto.PushTokenRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in household, its profiles and the wardrobe (docs/family-app.md §5, docs/app-v2.md §4). */
@RestController
@RequestMapping("/app/api")
public class FamilyMeController {

    private final FamilyAccountService account;
    private final PushTokenService pushTokens;
    private final HouseholdService household;

    public FamilyMeController(FamilyAccountService account, PushTokenService pushTokens, HouseholdService household) {
        this.account = account;
        this.pushTokens = pushTokens;
        this.household = household;
    }

    @GetMapping("/me")
    public MeDto me(@AuthenticationPrincipal FamilyPrincipal p) {
        return account.me(p);
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(@AuthenticationPrincipal FamilyPrincipal p) {
        account.deleteAccount(p);
    }

    // --- household (docs/app-v2.md §3.9) ---

    @PostMapping("/me/household/invite")
    @ResponseStatus(HttpStatus.CREATED)
    public Invite invite(@AuthenticationPrincipal FamilyPrincipal p) {
        return household.invite(p);
    }

    @PostMapping("/me/household/join")
    public MeDto join(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody JoinRequest req) {
        return household.join(p, req == null ? null : req.code());
    }

    /** Myself = leave; another adult of the household = remove them. */
    @DeleteMapping("/me/household/members/{parentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String parentId) {
        household.removeMember(p, parentId);
    }

    @PostMapping("/me/children")
    @ResponseStatus(HttpStatus.CREATED)
    public ChildDto addChild(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody NewChildRequest req) {
        return account.addChild(p, req);
    }

    @PutMapping("/me/children/{id}")
    public ChildDto updateChild(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                                @RequestBody NewChildRequest req) {
        return account.updateChild(p, id, req);
    }

    @DeleteMapping("/me/children/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeChild(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id) {
        account.removeChild(p, id);
    }

    @PostMapping("/me/profiles")
    @ResponseStatus(HttpStatus.CREATED)
    public Profile createProfile(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody ProfileRequest req) {
        return account.createProfile(p, req);
    }

    @PutMapping("/me/profiles/{id}")
    public Profile updateProfile(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                                 @RequestBody ProfileRequest req) {
        return account.updateProfile(p, id, req);
    }

    @DeleteMapping("/me/profiles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProfile(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id) {
        account.deleteProfile(p, id);
    }

    @PutMapping("/me/profiles/{id}/outfit")
    public Profile setOutfit(@AuthenticationPrincipal FamilyPrincipal p, @PathVariable String id,
                             @RequestBody OutfitRequest req) {
        return account.setOutfit(p, id, req);
    }

    @GetMapping("/wardrobe")
    public Wardrobe wardrobe() {
        return account.wardrobe();
    }

    @PutMapping("/me/leaderboard")
    public FamilyDto setLeaderboard(@AuthenticationPrincipal FamilyPrincipal p,
                                    @RequestBody LeaderboardOptInRequest req) {
        return account.setLeaderboardOptIn(p, req.optIn(), req.publicNickname());
    }

    @PostMapping("/push-tokens")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void registerPushToken(@AuthenticationPrincipal FamilyPrincipal p, @RequestBody PushTokenRequest req) {
        pushTokens.register(p, req.token(), req.platform());
    }
}
