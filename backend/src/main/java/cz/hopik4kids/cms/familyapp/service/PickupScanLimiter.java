package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.kernel.web.ApiException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/** Scans per admin user per minute (default 30): the short code space is far smaller than the token's. */
@Component
public class PickupScanLimiter {

    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final int perMinute;

    public PickupScanLimiter(@Value("${app.family.pickup-scan-per-minute:30}") int perMinute) {
        this.perMinute = perMinute;
    }

    public void check(String userId) {
        Bucket b = buckets.computeIfAbsent(userId == null ? "anonymous" : userId, k -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(perMinute).refillGreedy(perMinute, Duration.ofMinutes(1)).build())
                .build());
        if (!b.tryConsume(1)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Moc pokusů za sebou, zkus to prosím za minutu");
        }
    }

    /** For tests. */
    public void reset() {
        buckets.clear();
    }
}
