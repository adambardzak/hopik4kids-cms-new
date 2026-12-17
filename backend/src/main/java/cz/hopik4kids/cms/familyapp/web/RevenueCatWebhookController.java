package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.RevenueCatWebhookService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * RevenueCat webhook (docs/family-app.md §10). No family session: {@code SecurityConfig} permits the path,
 * {@code FamilyAuthFilter} skips it, and the shared secret in {@code Authorization} is checked here.
 */
@RestController
public class RevenueCatWebhookController {

    public static final String PATH = "/app/api/subscriptions/revenuecat";

    private final RevenueCatWebhookService webhook;

    public RevenueCatWebhookController(RevenueCatWebhookService webhook) {
        this.webhook = webhook;
    }

    @PostMapping(PATH)
    public void receive(@RequestHeader(value = "Authorization", required = false) String authorization,
                        @RequestBody(required = false) String body) {
        webhook.authorize(authorization);
        webhook.handle(body);
    }
}
