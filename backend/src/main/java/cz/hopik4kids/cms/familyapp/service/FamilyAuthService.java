package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppFamily;
import cz.hopik4kids.cms.familyapp.domain.AppLoginCode;
import cz.hopik4kids.cms.familyapp.domain.AppParent;
import cz.hopik4kids.cms.familyapp.repository.AppFamilyRepository;
import cz.hopik4kids.cms.familyapp.repository.AppLoginCodeRepository;
import cz.hopik4kids.cms.familyapp.repository.AppParentRepository;
import cz.hopik4kids.cms.familyapp.security.FamilySessionService;
import cz.hopik4kids.cms.kernel.email.EmailService;
import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Passwordless sign-in for the family app (docs/family-app.md §2, §4.7): a 6-digit code by e-mail,
 * stored only as a hash, 10 min TTL, max 5 attempts, single use. A successful verify creates the
 * family and parent on first sign-in and issues a session token.
 */
@Service
public class FamilyAuthService {

    static final int MAX_ATTEMPTS = 5;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern CODE = Pattern.compile("^\\d{6}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppLoginCodeRepository codes;
    private final AppParentRepository parents;
    private final AppFamilyRepository families;
    private final FamilySessionService sessions;
    private final LoginRateLimiter rateLimiter;
    private final PasswordEncoder encoder;
    private final EmailService email;
    private final Duration codeTtl;
    private final TransactionTemplate tx;
    /** App Store / Google Play review login: fixed code for one e-mail, no inbox needed. Off when blank. */
    private final String reviewEmail;
    private final String reviewCode;

    public FamilyAuthService(AppLoginCodeRepository codes, AppParentRepository parents,
                             AppFamilyRepository families, FamilySessionService sessions,
                             LoginRateLimiter rateLimiter, PasswordEncoder encoder, EmailService email,
                             PlatformTransactionManager txManager,
                             @Value("${app.family.login-code-ttl-minutes:10}") long codeTtlMinutes,
                             @Value("${app.family.review-email:}") String reviewEmail,
                             @Value("${app.family.review-code:}") String reviewCode) {
        this.codes = codes;
        this.parents = parents;
        this.families = families;
        this.sessions = sessions;
        this.rateLimiter = rateLimiter;
        this.encoder = encoder;
        this.email = email;
        this.codeTtl = Duration.ofMinutes(codeTtlMinutes);
        this.tx = new TransactionTemplate(txManager);
        boolean review = reviewEmail != null && !reviewEmail.isBlank() && reviewCode != null && !reviewCode.isBlank();
        this.reviewEmail = review ? reviewEmail.trim().toLowerCase(Locale.ROOT) : null;
        this.reviewCode = review ? reviewCode.trim() : null;
    }

    /**
     * Sends a fresh code. Behaves the same for known and unknown e-mails (never reveals an account).
     * Older codes for the e-mail stop working.
     */
    public void requestCode(String rawEmail, String ip) {
        String addr = normalizeEmail(rawEmail);
        rateLimiter.checkRequestCode(ip, addr);
        if (isReviewAccount(addr)) {
            return; // store reviewers use the configured code; same response, no e-mail
        }

        String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
        // Commit the code before the (slow) SMTP call; no DB transaction is held while mailing.
        tx.executeWithoutResult(status -> storeCode(addr, code));

        String body = """
                Dobrý den,

                váš přihlašovací kód do aplikace Hopík4Kids je:

                %s

                Kód platí %d minut. Pokud jste se nepřihlašovali, tento e-mail ignorujte.
                """.formatted(code, codeTtl.toMinutes());
        // Code only in the body: subjects are stored in email_log and logged on failure.
        if (!email.send(addr, "Přihlašovací kód do aplikace Hopík4Kids", body)) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_FAILED",
                    "E-mail se nepodařilo odeslat, zkuste to prosím za chvíli");
        }
    }

    private void storeCode(String addr, String code) {
        codes.deleteByEmail(addr);
        AppLoginCode c = new AppLoginCode();
        c.setEmail(addr);
        c.setCodeHash(encoder.encode(code));
        c.setExpiresAt(Instant.now().plus(codeTtl));
        codes.save(c);
    }

    /** Verifies the code and returns a new raw session token. Failed attempts are persisted. */
    @Transactional(noRollbackFor = ApiException.class)
    public String verify(String rawEmail, String rawCode) {
        String addr = normalizeEmail(rawEmail);
        String code = rawCode == null ? "" : rawCode.trim();

        if (isReviewAccount(addr)) {
            return verifyReview(addr, code);
        }
        AppLoginCode c = codes.findFirstByEmailOrderByCreatedAtDesc(addr).orElseThrow(FamilyAuthService::expired);
        if (c.getUsedAt() != null || !Instant.now().isBefore(c.getExpiresAt())) {
            throw expired();
        }
        if (c.getAttempts() >= MAX_ATTEMPTS) {
            throw tooManyAttempts();
        }
        if (!CODE.matcher(code).matches() || !encoder.matches(code, c.getCodeHash())) {
            c.setAttempts(c.getAttempts() + 1);
            codes.save(c);
            if (c.getAttempts() >= MAX_ATTEMPTS) {
                throw tooManyAttempts();
            }
            throw ApiException.badRequest("INVALID_CODE", "Kód nesedí, zkontrolujte ho prosím");
        }
        c.setUsedAt(Instant.now());
        codes.save(c);

        AppParent parent = parents.findByEmail(addr).orElseGet(() -> createAccount(addr));
        return sessions.issue(parent.getId());
    }

    /** Fixed code has no per-code attempt counter, so it gets its own attempt limit instead. */
    private String verifyReview(String addr, String code) {
        rateLimiter.checkReviewVerify(addr);
        boolean ok = MessageDigest.isEqual(
                code.getBytes(StandardCharsets.UTF_8), reviewCode.getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            throw ApiException.badRequest("INVALID_CODE", "Kód nesedí, zkontrolujte ho prosím");
        }
        AppParent parent = parents.findByEmail(addr).orElseGet(() -> createAccount(addr));
        return sessions.issue(parent.getId());
    }

    private boolean isReviewAccount(String addr) {
        return reviewEmail != null && reviewEmail.equals(addr);
    }

    public void signOut(String rawToken) {
        sessions.revoke(rawToken);
    }

    private AppParent createAccount(String addr) {
        AppFamily family = families.save(new AppFamily());
        AppParent parent = new AppParent();
        parent.setFamilyId(family.getId());
        parent.setEmail(addr);
        parent.setLastSeenAt(Instant.now());
        return parents.save(parent);
    }

    static String normalizeEmail(String raw) {
        String addr = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (addr.length() > 254 || !EMAIL.matcher(addr).matches()) {
            throw ApiException.badRequest("INVALID_EMAIL", "Zadejte prosím platný e-mail");
        }
        return addr;
    }

    private static ApiException expired() {
        return ApiException.badRequest("CODE_EXPIRED", "Kód už neplatí, nechte si poslat nový");
    }

    private static ApiException tooManyAttempts() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                "Příliš mnoho pokusů, nechte si poslat nový kód");
    }
}
