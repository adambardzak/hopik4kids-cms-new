package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.familyapp.service.FamilyAccountService;
import cz.hopik4kids.cms.familyapp.service.PushTokenService;
import cz.hopik4kids.cms.familyapp.web.dto.ChildDto;
import cz.hopik4kids.cms.familyapp.web.dto.FamilyDto;
import cz.hopik4kids.cms.familyapp.web.dto.LeaderboardOptInRequest;
import cz.hopik4kids.cms.familyapp.web.dto.MeDto;
import cz.hopik4kids.cms.familyapp.web.dto.NewChildRequest;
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

/** The signed-in family (docs/family-app.md §5). Authenticated by {@code FamilyAuthFilter}. */
@RestController
@RequestMapping("/app/api")
public class FamilyMeController {

    private final FamilyAccountService account;
    private final PushTokenService pushTokens;

    public FamilyMeController(FamilyAccountService account, PushTokenService pushTokens) {
        this.account = account;
        this.pushTokens = pushTokens;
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
