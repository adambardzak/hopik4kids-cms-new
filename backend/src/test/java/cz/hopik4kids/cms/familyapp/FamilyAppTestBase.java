package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.hopik4kids.cms.familyapp.domain.SchoolKind;
import cz.hopik4kids.cms.familyapp.schools.SchoolImportService;
import cz.hopik4kids.cms.familyapp.schools.SchoolRegisterClient;
import cz.hopik4kids.cms.familyapp.service.CrewCodeLimiter;
import cz.hopik4kids.cms.familyapp.service.LoginRateLimiter;
import cz.hopik4kids.cms.kernel.email.EmailService;
import cz.hopik4kids.cms.usersrbac.repository.UserRepository;
import cz.hopik4kids.cms.usersrbac.security.AppUserPrincipal;
import cz.hopik4kids.cms.usersrbac.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full Spring context against a real Postgres (Flyway migrations included); e-mail and the school register
 * are mocked. Schools come from small register fixtures in {@code src/test/resources/schools} (Plzeň,
 * Praha, Hradec Králové, villages), imported once per class.
 */
@SpringBootTest
@AutoConfigureMockMvc
abstract class FamilyAppTestBase {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected LoginRateLimiter rateLimiter;
    @Autowired protected CrewCodeLimiter crewLimiter;
    @Autowired protected SchoolImportService schoolImport;
    @Autowired protected cz.hopik4kids.cms.familyapp.service.PickupScanLimiter scanLimiter;
    @Autowired protected JwtService jwtService;
    @Autowired protected UserRepository users;

    @MockitoBean protected EmailService emailService;
    @MockitoBean protected SchoolRegisterClient registerClient;

    /** Plzeň kindergartens / primary schools from the fixtures (place ids). */
    protected static final String MS_37 = "107543206";
    protected static final String MS_46 = "107543214";
    protected static final String MS_16 = "107543257";
    protected static final String ZS_PODMOSTNI = "049777726";

    @BeforeEach
    void baseSetUp() {
        rateLimiter.reset();
        scanLimiter.reset();
        crewLimiter.reset();
        importSchoolFixtures();
        when(emailService.send(anyString(), anyString(), anyString())).thenReturn(true);
    }

    protected static String uniqueEmail() {
        return "rodic-" + UUID.randomUUID() + "@example.cz";
    }

    protected ResultActions postJson(String url, Object body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    /** Requests a code and returns it, read from the (mocked) e-mail body. */
    protected String requestCode(String email) throws Exception {
        postJson("/app/api/auth/request-code", new Req(email)).andExpect(status().isNoContent());
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(emailService, atLeastOnce()).send(eq(email.toLowerCase()), anyString(), body.capture());
        Matcher m = Pattern.compile("\\b(\\d{6})\\b").matcher(body.getValue());
        if (!m.find()) {
            throw new AssertionError("No code in e-mail");
        }
        return m.group(1);
    }

    protected ResultActions verifyCode(String email, String code) throws Exception {
        return postJson("/app/api/auth/verify", new VerifyReq(email, code));
    }

    protected String signIn(String email) throws Exception {
        String code = requestCode(email);
        String body = verifyCode(email, code).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("accessToken").asText();
    }

    /** Signs in and creates the parent's own adult profile (docs/app-v2.md: the phone's data counts for it). */
    protected String signInAdult(String email) throws Exception {
        String token = signIn(email);
        createProfile(token, "adult", "Táta", "bear", null);
        return token;
    }

    /** {@code POST /app/api/me/profiles}, returns the new profile's id. */
    protected String createProfile(String token, String kind, String nickname, String avatar, String schoolId)
            throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("kind", kind);
        body.put("nickname", nickname);
        body.put("avatar", avatar);
        body.put("schoolId", schoolId);
        return read(mvc.perform(post("/app/api/me/profiles").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated())).get("id").asText();
    }

    /** The household's first profile (as in {@code GET /app/api/me}). */
    protected String firstProfileId(String token) throws Exception {
        return read(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/app/api/me")
                .header("Authorization", bearer(token)))).at("/profiles/0/id").asText();
    }

    protected JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    protected String adminJwt() {
        return jwtService.issue(new AppUserPrincipal(users.findByEmail("owner@hopik4kids.cz").orElseThrow()));
    }

    protected static byte[] fixture(String name) {
        try (InputStream in = FamilyAppTestBase.class.getResourceAsStream("/schools/" + name)) {
            if (in == null) {
                throw new IllegalArgumentException("No fixture " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Idempotent upsert of both fixtures (re-activates places a test deactivated). */
    protected void importSchoolFixtures() {
        schoolImport.apply(Map.of(SchoolKind.KINDERGARTEN, fixture("ms.csv"), SchoolKind.PRIMARY, fixture("zs.csv")));
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }

    record Req(String email) {
    }

    record VerifyReq(String email, String code) {
    }
}
