package cz.hopik4kids.cms.kernel.modules;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Feature packages. schedule, billing and content are what is sold; {@code app} (the family app)
 * is Hopík4Kids-specific and not part of the product, so every other customer runs with
 * {@code CMS_MODULES_DISABLED=app}. The core (programs, places, team, registrations, consents, waitlist,
 * bulk e-mail) is always on; each package below can be switched off per deployment with
 * {@code CMS_MODULES_DISABLED=billing,app}. A switched-off package disappears from the admin menu
 * and its API answers 404, so a customer on a smaller plan cannot reach it by URL either.
 * <p>
 * Deliberately configuration, not a database flag: the customer's own owner must not be able to
 * enable what the plan does not include. Move it to a table once there is a licensing flow.
 */
@Component
public class ProductModules {

    public record Module(String key, String label, String description, List<String> apiPrefixes) {
    }

    public static final Map<String, Module> ALL = new LinkedHashMap<>();

    static {
        add("schedule", "Provoz", "Rozvrh, docházka, záznamy z lekcí, směny a výkazy práce",
                "/admin/api/schedule", "/admin/api/attendance", "/admin/api/shifts",
                "/admin/api/lesson-logs", "/admin/api/work-logs", "/admin/api/work-reports");
        add("billing", "Finance", "Fakturace, párování plateb a doklady",
                "/admin/api/billing", "/admin/api/records");
        add("content", "Web a obsah", "Aktuality, dokumenty, marketing a PR plán",
                "/admin/api/articles", "/admin/api/documents", "/admin/api/marketing",
                "/admin/api/pr-plan", "/api/articles");
        add("app", "Aplikace Hopík", "Jen pro Hopík4Kids, neprodává se: výzvy, odměny, domácnosti, šatník a další",
                "/admin/api/family-app", "/app/api");
    }

    private static void add(String key, String label, String description, String... prefixes) {
        ALL.put(key, new Module(key, label, description, List.of(prefixes)));
    }

    private final Set<String> disabled;

    public ProductModules(@Value("${app.modules.disabled:}") String disabled) {
        this.disabled = Arrays.stream(disabled.split(","))
                .map(String::trim)
                .filter(ALL::containsKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isEnabled(String key) {
        return !disabled.contains(key);
    }

    public List<String> enabledKeys() {
        return ALL.keySet().stream().filter(this::isEnabled).toList();
    }

    /** The disabled package a request path belongs to, or null when it is allowed. */
    public Module blockedBy(String uri) {
        for (Module m : ALL.values()) {
            if (isEnabled(m.key())) {
                continue;
            }
            for (String p : m.apiPrefixes()) {
                if (uri.equals(p) || uri.startsWith(p + "/")) {
                    return m;
                }
            }
        }
        return null;
    }
}
