package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.security.FamilyAuthFilter;
import cz.hopik4kids.cms.familyapp.service.FamilyAuthService;
import cz.hopik4kids.cms.familyapp.web.dto.RequestCodeRequest;
import cz.hopik4kids.cms.familyapp.web.dto.SessionDto;
import cz.hopik4kids.cms.familyapp.web.dto.VerifyCodeRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Passwordless sign-in for the family app (docs/family-app.md §5). Public; rate-limited in the service. */
@RestController
@RequestMapping("/app/api/auth")
public class FamilyAuthController {

    private final FamilyAuthService auth;

    public FamilyAuthController(FamilyAuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/request-code")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void requestCode(@RequestBody RequestCodeRequest req, HttpServletRequest http) {
        auth.requestCode(req.email(), clientIp(http));
    }

    @PostMapping("/verify")
    public SessionDto verify(@RequestBody VerifyCodeRequest req) {
        return new SessionDto(auth.verify(req.email(), req.code()));
    }

    /** Revokes the session of the bearer token. Always 204, also for unknown tokens. */
    @PostMapping("/sign-out")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signOut(HttpServletRequest http) {
        auth.signOut(FamilyAuthFilter.bearer(http));
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
