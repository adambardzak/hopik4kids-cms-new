package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.kernel.web.ApiException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rate limits for {@code request-code} (docs/family-app.md §4.7): per e-mail 1× / 30 s and 5× / hour,
 * per IP 20× / hour. In-memory and per instance, like {@code RegistrationRateLimitFilter}.
 * Applied to every e-mail alike, so the response never reveals whether an account exists.
 */
@Component
public class LoginRateLimiter {

    private final ConcurrentHashMap<String, Bucket> byEmail = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> byIp = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Bucket> reviewVerify = new ConcurrentHashMap<>();

    public void checkRequestCode(String ip, String email) {
        // Check the IP first so a flood from one address doesn't burn other people's e-mail quota.
        Bucket ipBucket = byIp.computeIfAbsent(ip == null ? "unknown" : ip, k -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(20).refillGreedy(20, Duration.ofHours(1)).build())
                .build());
        if (!ipBucket.tryConsume(1)) {
            throw tooMany();
        }
        Bucket emailBucket = byEmail.computeIfAbsent(email, k -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(1).refillIntervally(1, Duration.ofSeconds(30)).build())
                .addLimit(Bandwidth.builder().capacity(5).refillGreedy(5, Duration.ofHours(1)).build())
                .build());
        if (!emailBucket.tryConsume(1)) {
            throw tooMany();
        }
    }

    /** Store-review login has a fixed code: 10 verify attempts per hour so it can't be brute-forced. */
    public void checkReviewVerify(String email) {
        Bucket bucket = reviewVerify.computeIfAbsent(email, k -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(10).refillGreedy(10, Duration.ofHours(1)).build())
                .build());
        if (!bucket.tryConsume(1)) {
            throw tooMany();
        }
    }

    /** For tests. */
    public void reset() {
        byEmail.clear();
        byIp.clear();
        reviewVerify.clear();
    }

    private static ApiException tooMany() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                "Příliš mnoho pokusů, zkuste to prosím za chvíli");
    }
}
