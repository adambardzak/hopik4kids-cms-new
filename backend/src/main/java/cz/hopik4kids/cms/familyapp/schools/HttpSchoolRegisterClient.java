package cz.hopik4kids.cms.familyapp.schools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.hopik4kids.cms.familyapp.domain.SchoolKind;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * The public (undocumented) API behind https://isv.gov.cz/rssz/ (MŠMT school register). The kind's id is
 * looked up in the "druh-ssz" list by its code (A00, B00) on every run, since it is a UUID that may change.
 */
@Component
public class HttpSchoolRegisterClient implements SchoolRegisterClient {

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final ObjectMapper json;
    private final String baseUrl;

    public HttpSchoolRegisterClient(ObjectMapper json,
                                    @Value("${app.family.schools.register-url:https://isv.gov.cz/rssz/api/v1}") String baseUrl) {
        this.json = json;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    @Override
    public byte[] exportPlaces(SchoolKind kind) throws IOException, InterruptedException {
        String kindId = kindId(kind);
        byte[] body = json.writeValueAsBytes(Map.of("druhSkoly", List.of(kindId), "zobrazit", "PLATNE"));
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/sub/export/MISTA_VYUKY/CSV"))
                .timeout(Duration.ofMinutes(3))
                .header("Accept", "text/csv, application/octet-stream, */*")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<byte[]> res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (res.statusCode() / 100 != 2) {
            throw new IOException("Rejstřík škol vrátil HTTP " + res.statusCode() + " pro export " + kind.registerCode());
        }
        return res.body();
    }

    private String kindId(SchoolKind kind) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/lov/druh-ssz"))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() / 100 != 2) {
            throw new IOException("Rejstřík škol vrátil HTTP " + res.statusCode() + " pro seznam druhů škol");
        }
        // The list has retired duplicates of some codes ("platna": false); take the valid one.
        for (JsonNode item : json.readTree(res.body())) {
            if (kind.registerCode().equals(item.path("kod").asText()) && item.path("platna").asBoolean(true)) {
                return item.path("id").asText();
            }
        }
        throw new IOException("Rejstřík škol nezná druh " + kind.registerCode());
    }
}
