package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppPushToken;
import cz.hopik4kids.cms.familyapp.repository.AppPushTokenRepository;
import cz.hopik4kids.cms.familyapp.security.FamilyPrincipal;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/** Expo push tokens (docs/family-app.md §7). A token belongs to the parent who registered it last. */
@Service
public class PushTokenService {

    private static final Set<String> PLATFORMS = Set.of("ios", "android");

    private final AppPushTokenRepository tokens;

    public PushTokenService(AppPushTokenRepository tokens) {
        this.tokens = tokens;
    }

    @Transactional
    public void register(FamilyPrincipal p, String rawToken, String rawPlatform) {
        String token = rawToken == null ? "" : rawToken.trim();
        if (token.isEmpty() || token.length() > 255) {
            throw ApiException.badRequest("INVALID_PUSH_TOKEN", "Neplatný push token");
        }
        String platform = rawPlatform == null ? "" : rawPlatform.trim().toLowerCase();
        if (!PLATFORMS.contains(platform)) {
            throw ApiException.badRequest("INVALID_PLATFORM", "Neplatná platforma");
        }
        AppPushToken t = tokens.findByToken(token).orElseGet(AppPushToken::new);
        t.setToken(token);
        t.setParentId(p.parentId());
        t.setPlatform(platform);
        tokens.save(t);
    }
}
