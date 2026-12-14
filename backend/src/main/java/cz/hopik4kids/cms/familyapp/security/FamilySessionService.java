package cz.hopik4kids.cms.familyapp.security;

import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.domain.AppSession;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.repository.AppSessionRepository;
import cz.hopik4kids.cms.kernel.crypto.TokenGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Family-app sessions (docs/family-app.md §2): opaque random 256-bit bearer token, only its SHA-256
 * hash is stored, valid 90 days and extended on use. Revoked by deleting the row.
 */
@Service
public class FamilySessionService {

    /** Don't write to the DB on every request: extend at most once per this interval. */
    static final Duration TOUCH_INTERVAL = Duration.ofHours(1);

    private final AppSessionRepository sessions;
    private final AppParentRepository parents;
    private final Duration ttl;

    public FamilySessionService(AppSessionRepository sessions, AppParentRepository parents,
                                @Value("${app.family.session-ttl-days:90}") long ttlDays) {
        this.sessions = sessions;
        this.parents = parents;
        this.ttl = Duration.ofDays(ttlDays);
    }

    /** Creates a session and returns the raw token. The raw token is never stored. */
    @Transactional
    public String issue(String parentId) {
        String token = TokenGenerator.randomToken();
        Instant now = Instant.now();
        AppSession s = new AppSession();
        s.setParentId(parentId);
        s.setTokenHash(TokenGenerator.hash(token));
        s.setExpiresAt(now.plus(ttl));
        s.setLastUsedAt(now);
        sessions.save(s);
        return token;
    }

    /** Resolves a raw bearer token to a principal, extending the session. Empty if unknown or expired. */
    @Transactional
    public Optional<FamilyPrincipal> authenticate(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Optional<AppSession> found = sessions.findByTokenHash(TokenGenerator.hash(token));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AppSession s = found.get();
        Instant now = Instant.now();
        if (!now.isBefore(s.getExpiresAt())) {
            sessions.delete(s);
            return Optional.empty();
        }
        Optional<AppParent> parent = parents.findById(s.getParentId());
        if (parent.isEmpty()) {
            return Optional.empty();
        }
        if (s.getLastUsedAt() == null || s.getLastUsedAt().plus(TOUCH_INTERVAL).isBefore(now)) {
            s.setLastUsedAt(now);
            s.setExpiresAt(now.plus(ttl));
            parent.get().setLastSeenAt(now);
        }
        return Optional.of(new FamilyPrincipal(parent.get().getId(), parent.get().getFamilyId(), s.getId()));
    }

    /** Revokes the session for a raw token, if any. Idempotent. */
    @Transactional
    public void revoke(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        sessions.findByTokenHash(TokenGenerator.hash(token)).ifPresent(sessions::delete);
    }
}
