package cz.hopik4kids.cms.familyapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.hopik4kids.cms.core.domain.Location;
import cz.hopik4kids.cms.core.domain.LocationKind;
import cz.hopik4kids.cms.core.repository.LocationRepository;
import cz.hopik4kids.cms.familyapp.domain.KindergartenClass;
import cz.hopik4kids.cms.familyapp.repository.KindergartenClassRepository;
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

/** Full Spring context against a real Postgres (Flyway migrations included); e-mail is mocked. */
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
    @Autowired protected LocationRepository locations;
    @Autowired protected KindergartenClassRepository classes;
    @Autowired protected LoginRateLimiter rateLimiter;
    @Autowired protected cz.hopik4kids.cms.familyapp.service.PickupScanLimiter scanLimiter;
    @Autowired protected JwtService jwtService;
    @Autowired protected UserRepository users;

    @MockitoBean protected EmailService emailService;

    @BeforeEach
    void baseSetUp() {
        rateLimiter.reset();
        scanLimiter.reset();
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

    protected JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    protected String adminJwt() {
        return jwtService.issue(new AppUserPrincipal(users.findByEmail("owner@hopik4kids.cz").orElseThrow()));
    }

    protected Location kindergarten(boolean inApp) {
        Location l = new Location();
        l.setName("MŠ Test " + UUID.randomUUID().toString().substring(0, 8));
        l.setKind(LocationKind.KINDERGARTEN);
        l.setCity("Plzeň");
        l.setInFamilyApp(inApp);
        return locations.save(l);
    }

    protected KindergartenClass kgClass(Location l, String name, boolean active) {
        KindergartenClass c = new KindergartenClass();
        c.setLocationId(l.getId());
        c.setName(name);
        c.setActive(active);
        return classes.save(c);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }

    record Req(String email) {
    }

    record VerifyReq(String email, String code) {
    }
}
