package cz.hopik4kids.cms.familyapp.push;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** POST to the Expo push API (https://docs.expo.dev/push-notifications/sending-notifications/). */
@Component
public class HttpExpoPushTransport implements ExpoPushTransport {

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json;
    private final URI url;
    private final String accessToken;

    public HttpExpoPushTransport(ObjectMapper json,
                                 @Value("${app.family.push.expo-url:https://exp.host/--/api/v2/push/send}") String url,
                                 @Value("${app.family.push.expo-access-token:}") String accessToken) {
        this.json = json;
        this.url = URI.create(url);
        this.accessToken = accessToken == null || accessToken.isBlank() ? null : accessToken.trim();
    }

    @Override
    public List<ExpoPushTicket> send(List<ExpoPushMessage> batch) throws IOException, InterruptedException {
        HttpRequest.Builder req = HttpRequest.newBuilder(url)
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(batch)));
        if (accessToken != null) {
            req.header("Authorization", "Bearer " + accessToken);
        }
        HttpResponse<String> res = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() / 100 != 2) {
            throw new IOException("Expo push HTTP " + res.statusCode() + ": " + truncate(res.body()));
        }
        JsonNode data = json.readTree(res.body()).get("data");
        List<ExpoPushTicket> tickets = new ArrayList<>();
        if (data != null && data.isArray()) {
            for (JsonNode n : data) {
                tickets.add(json.treeToValue(n, ExpoPushTicket.class));
            }
        }
        return tickets;
    }

    private static String truncate(String s) {
        return s == null ? "" : s.length() > 300 ? s.substring(0, 300) : s;
    }
}
