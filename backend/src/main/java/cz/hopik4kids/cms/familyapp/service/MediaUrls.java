package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.core.domain.Media;
import cz.hopik4kids.cms.core.repository.MediaRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Absolute URL of a media row for the app (logos, reward images). Uploads already store the full
 * public URL ({@code app.media.public-base-url} + file, see MediaService); relative ones are prefixed.
 */
@Component
public class MediaUrls {

    private final MediaRepository media;
    private final String publicBaseUrl;

    public MediaUrls(MediaRepository media, @Value("${app.media.public-base-url}") String publicBaseUrl) {
        this.media = media;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    public String url(String mediaId) {
        if (mediaId == null) {
            return null;
        }
        return media.findById(mediaId).map(Media::getUrl).map(this::absolute).orElse(null);
    }

    public boolean exists(String mediaId) {
        return mediaId != null && media.existsById(mediaId);
    }

    private String absolute(String url) {
        if (url == null || url.startsWith("http://") || url.startsWith("https://")) {
            return url;
        }
        return publicBaseUrl + "/" + url.replaceAll("^/+", "");
    }
}
