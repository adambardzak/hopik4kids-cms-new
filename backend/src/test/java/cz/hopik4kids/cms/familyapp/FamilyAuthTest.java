package cz.hopik4kids.cms.familyapp;

import cz.hopik4kids.cms.familyapp.domain.AppLoginCode;
import cz.hopik4kids.cms.familyapp.domain.AppSession;
import cz.hopik4kids.cms.familyapp.repository.AppLoginCodeRepository;
import cz.hopik4kids.cms.familyapp.repository.AppSessionRepository;
import cz.hopik4kids.cms.kernel.crypto.TokenGenerator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Code verification, sessions and the separation of family tokens from admin JWTs. */
class FamilyAuthTest extends FamilyAppTestBase {

    @Autowired AppLoginCodeRepository codes;
    @Autowired AppSessionRepository sessions;

    private AppLoginCode storedCode(String email) {
        return codes.findAll().stream().filter(c -> c.getEmail().equals(email)).findFirst().orElseThrow();
    }

    // --- login code -----------------------------------------------------------

    @Test
    void signInCreatesFamilyAndReturnsMe() throws Exception {
        String email = uniqueEmail();
        String token = signIn(email.toUpperCase());

        mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parent.email").value(email))
                .andExpect(jsonPath("$.parent.familyId").isString())
                .andExpect(jsonPath("$.parent.createdAt").isString())
                .andExpect(jsonPath("$.family.parentIds.length()").value(1))
                .andExpect(jsonPath("$.family.childIds.length()").value(0))
                .andExpect(jsonPath("$.family.leaderboardOptIn").value(false))
                .andExpect(jsonPath("$.family.publicNickname").isEmpty())
                .andExpect(jsonPath("$.children.length()").value(0));
    }

    @Test
    void codeIsStoredHashed() throws Exception {
        String email = uniqueEmail();
        String code = requestCode(email);
        AppLoginCode stored = storedCode(email);
        assertThat(stored.getCodeHash()).isNotEqualTo(code).doesNotContain(code);
        assertThat(stored.getExpiresAt()).isBetween(Instant.now().plus(Duration.ofMinutes(9)), Instant.now().plus(Duration.ofMinutes(11)));
    }

    @Test
    void expiredCodeIsRejected() throws Exception {
        String email = uniqueEmail();
        String code = requestCode(email);
        AppLoginCode stored = storedCode(email);
        stored.setExpiresAt(Instant.now().minusSeconds(1));
        codes.save(stored);

        verifyCode(email, code).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("CODE_EXPIRED"));
    }

    @Test
    void codeIsSingleUse() throws Exception {
        String email = uniqueEmail();
        String code = requestCode(email);
        verifyCode(email, code).andExpect(status().isOk());
        verifyCode(email, code).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("CODE_EXPIRED"));
    }

    @Test
    void fiveWrongAttemptsLockTheCode() throws Exception {
        String email = uniqueEmail();
        String code = requestCode(email);
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 1; i <= 4; i++) {
            verifyCode(email, wrong).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_CODE"));
        }
        verifyCode(email, wrong).andExpect(status().isTooManyRequests());
        // Even the right code no longer works.
        verifyCode(email, code).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("TOO_MANY_ATTEMPTS"));
        assertThat(storedCode(email).getAttempts()).isEqualTo(5);
    }

    @Test
    void newCodeReplacesTheOldOne() throws Exception {
        String email = uniqueEmail();
        String first = requestCode(email);
        rateLimiter.reset(); // skip the 30 s wait
        String second = requestCode(email);
        if (!first.equals(second)) {
            verifyCode(email, first).andExpect(status().isBadRequest());
        }
        verifyCode(email, second).andExpect(status().isOk());
    }

    @Test
    void requestCodeIsRateLimitedPerEmail() throws Exception {
        String email = uniqueEmail();
        requestCode(email);
        postJson("/app/api/auth/request-code", new Req(email)).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void knownAndUnknownEmailsLookTheSame() throws Exception {
        String known = uniqueEmail();
        signIn(known);
        rateLimiter.reset();
        var a = postJson("/app/api/auth/request-code", new Req(known)).andReturn().getResponse();
        var b = postJson("/app/api/auth/request-code", new Req(uniqueEmail())).andReturn().getResponse();
        assertThat(a.getStatus()).isEqualTo(204).isEqualTo(b.getStatus());
        assertThat(a.getContentAsString()).isEqualTo(b.getContentAsString()).isEmpty();
    }

    @Test
    void codeIsNotInTheSubject() throws Exception {
        String email = uniqueEmail();
        String code = requestCode(email);
        org.mockito.ArgumentCaptor<String> subject = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(emailService).send(org.mockito.ArgumentMatchers.eq(email), subject.capture(),
                org.mockito.ArgumentMatchers.anyString());
        assertThat(subject.getValue()).doesNotContain(code);
    }

    @Test
    void malformedBodyIs400() throws Exception {
        mvc.perform(post("/app/api/auth/verify").contentType("application/json").content("{"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidEmailIsRejected() throws Exception {
        postJson("/app/api/auth/request-code", new Req("nope")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_EMAIL"));
    }

    // --- sessions -------------------------------------------------------------

    @Test
    void sessionTokenIsRandomAndStoredAsSha256() throws Exception {
        String token = signIn(uniqueEmail());
        assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32); // 256 bits
        AppSession s = sessions.findByTokenHash(TokenGenerator.hash(token)).orElseThrow();
        assertThat(s.getTokenHash()).hasSize(64).isNotEqualTo(token);
        assertThat(s.getExpiresAt()).isAfter(Instant.now().plus(Duration.ofDays(89)));
        assertThat(sessions.findAll()).noneMatch(x -> x.getTokenHash().equals(token));
    }

    @Test
    void expiredSessionIsRejected() throws Exception {
        String token = signIn(uniqueEmail());
        AppSession s = sessions.findByTokenHash(TokenGenerator.hash(token)).orElseThrow();
        s.setExpiresAt(Instant.now().minusSeconds(1));
        sessions.save(s);

        mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    void sessionIsExtendedOnUse() throws Exception {
        String token = signIn(uniqueEmail());
        AppSession s = sessions.findByTokenHash(TokenGenerator.hash(token)).orElseThrow();
        s.setExpiresAt(Instant.now().plus(Duration.ofDays(1)));
        s.setLastUsedAt(Instant.now().minus(Duration.ofHours(2)));
        sessions.save(s);

        mvc.perform(get("/app/api/me").header("Authorization", bearer(token))).andExpect(status().isOk());

        AppSession after = sessions.findById(s.getId()).orElseThrow();
        assertThat(after.getExpiresAt()).isAfter(Instant.now().plus(Duration.ofDays(89)));
    }

    @Test
    void signOutRevokesTheSession() throws Exception {
        String token = signIn(uniqueEmail());
        mvc.perform(post("/app/api/auth/sign-out").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized());
        // Idempotent, also without a token.
        mvc.perform(post("/app/api/auth/sign-out")).andExpect(status().isNoContent());
    }

    @Test
    void missingOrUnknownTokenIs401() throws Exception {
        mvc.perform(get("/app/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/app/api/me").header("Authorization", bearer("garbage")))
                .andExpect(status().isUnauthorized());
    }

    // --- filter separation ------------------------------------------------------

    @Test
    void adminJwtDoesNotAuthenticateTheAppApi() throws Exception {
        String jwt = adminJwt();
        // Sanity: the JWT is valid on /admin.
        mvc.perform(get("/admin/api/family-app/kindergartens").header("Authorization", bearer(jwt)))
                .andExpect(status().isOk());
        mvc.perform(get("/app/api/me").header("Authorization", bearer(jwt)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/app/api/kindergartens").header("Authorization", bearer(jwt)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void familyTokenDoesNotAuthenticateTheAdminApi() throws Exception {
        String token = signIn(uniqueEmail());
        int adminStatus = mvc.perform(get("/admin/api/family-app/kindergartens").header("Authorization", bearer(token)))
                .andReturn().getResponse().getStatus();
        assertThat(adminStatus).isIn(401, 403);
        int meStatus = mvc.perform(get("/admin/api/users").header("Authorization", bearer(token)))
                .andReturn().getResponse().getStatus();
        assertThat(meStatus).isIn(401, 403);
    }
}
