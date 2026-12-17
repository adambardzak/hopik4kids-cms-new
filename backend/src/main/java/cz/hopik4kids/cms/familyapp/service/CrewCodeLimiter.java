package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.kernel.web.ApiException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/** Crew code lookups (preview + join together) per family per minute (default 10), so codes can't be guessed. */
@Component
public class CrewCodeLimiter {

    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final int perMinute;

    public CrewCodeLimiter(@Value("${app.family.crew-code-per-minute:10}") int perMinute) {
        this.perMinute = perMinute;
    }

    public void check(String familyId) {
        Bucket b = buckets.computeIfAbsent(familyId, k -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(perMinute).refillGreedy(perMinute, Duration.ofMinutes(1)).build())
                .build());
        if (!b.tryConsume(1)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Příliš mnoho pokusů, zkuste to prosím za minutu");
        }
    }

    /** For tests. */
    public void reset() {
        buckets.clear();
    }
}
