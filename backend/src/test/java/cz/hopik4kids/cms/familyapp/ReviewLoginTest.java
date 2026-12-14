package cz.hopik4kids.cms.familyapp;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** App Store / Google Play review login: fixed code for one configured e-mail, no e-mail sent. */
@TestPropertySource(properties = {
        "app.family.review-email=Review@Hopik4kids.cz",
        "app.family.review-code=482913"
})
class ReviewLoginTest extends FamilyAppTestBase {

    private static final String EMAIL = "review@hopik4kids.cz";

    @Test
    void reviewerSignsInWithFixedCodeWithoutEmail() throws Exception {
        postJson("/app/api/auth/request-code", new Req(EMAIL)).andExpect(status().isNoContent());
        verify(emailService, never()).send(anyString(), anyString(), anyString());

        verifyCode(EMAIL, "000000").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_CODE"));
        String token = json.readTree(verifyCode(EMAIL, "482913").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asText();
        mvc.perform(get("/app/api/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.parent.email").value(EMAIL));
    }

    @Test
    void rateLimitsStillApply() throws Exception {
        postJson("/app/api/auth/request-code", new Req(EMAIL)).andExpect(status().isNoContent());
        postJson("/app/api/auth/request-code", new Req(EMAIL)).andExpect(status().isTooManyRequests());

        int lastStatus = 0;
        for (int i = 0; i < 11; i++) {
            lastStatus = verifyCode(EMAIL, "111111").andReturn().getResponse().getStatus();
        }
        assertThat(lastStatus).isEqualTo(429);
        // Locked out even with the right code until the window refills.
        verifyCode(EMAIL, "482913").andExpect(status().isTooManyRequests());
    }

    @Test
    void otherEmailsStillGetACode() throws Exception {
        String email = uniqueEmail();
        String code = requestCode(email);
        verifyCode(email, code).andExpect(status().isOk());
    }
}
