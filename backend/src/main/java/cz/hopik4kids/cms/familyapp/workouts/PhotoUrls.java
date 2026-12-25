package cz.hopik4kids.cms.familyapp.workouts;

import cz.hopik4kids.cms.familyapp.domain.WorkoutPhoto;
import cz.hopik4kids.cms.familyapp.service.MediaUrls;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Signed, expiring photo URLs (docs/app-v2.md §3.7): {@code <base>/<photoId>.jpg?e=<expiry>&s=<signature>}.
 * Whoever got the URL from the API can load the photo until it expires; a guessed or forwarded-and-expired URL
 * gets 404. The expiry is rounded up to a {@link #WINDOW} boundary so the URL stays the same for hours and the
 * app's image cache keeps working. App URLs stop working the moment an admin removes the photo or the workout is
 * deleted; admin URLs ({@code a=1} in the signature) still show removed photos for the report review.
 * <p>The HMAC key is derived from the JWT secret, so there is no extra secret to manage.
 */
@Component
public class PhotoUrls {

    static final Duration MIN_TTL = Duration.ofHours(24);
    static final Duration WINDOW = Duration.ofHours(6);

    private final String baseUrl;
    private final byte[] key;
    private final MediaUrls mediaUrls;

    public PhotoUrls(@Value("${app.family.photo-base-url}") String baseUrl,
                     @Value("${app.jwt.secret}") String jwtSecret, MediaUrls mediaUrls) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.key = hmac(jwtSecret.getBytes(StandardCharsets.UTF_8), "hopik-workout-photo-url");
        this.mediaUrls = mediaUrls;
    }

    /** For the app: stops working once the photo is removed. */
    public String forApp(WorkoutPhoto photo) {
        return url(photo, false);
    }

    /** For the admin: also shows a removed photo. */
    public String forAdmin(WorkoutPhoto photo) {
        return url(photo, true);
    }

    /** True when {@code signature} matches and {@code expiresAt} (epoch seconds) hasn't passed. */
    public boolean verify(String photoId, long expiresAt, boolean admin, String signature) {
        if (signature == null || Instant.now().getEpochSecond() >= expiresAt) {
            return false;
        }
        byte[] expected = sign(photoId, expiresAt, admin).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII));
    }

    private String url(WorkoutPhoto photo, boolean admin) {
        if (photo.getFileName() == null) {
            return mediaUrls.url(photo.getMediaId()); // uploaded before V41, public media store
        }
        long window = WINDOW.getSeconds();
        long earliest = Instant.now().plus(MIN_TTL).getEpochSecond();
        long expiresAt = (earliest + window - 1) / window * window;
        return baseUrl + "/" + photo.getId() + ".jpg?e=" + expiresAt + (admin ? "&a=1" : "")
                + "&s=" + sign(photo.getId(), expiresAt, admin);
    }

    private String sign(String photoId, long expiresAt, boolean admin) {
        String payload = photoId + ":" + expiresAt + ":" + (admin ? "a" : "u");
        byte[] mac = hmac(key, payload);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac);
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
