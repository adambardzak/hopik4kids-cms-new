package cz.hopik4kids.cms.core.service;

import cz.hopik4kids.cms.core.domain.Media;
import cz.hopik4kids.cms.core.repository.MediaRepository;
import cz.hopik4kids.cms.kernel.web.ApiException;
import cz.hopik4kids.cms.usersrbac.service.AuditService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.UUID;

/**
 * Media upload to local disk (prd §5.6, §11 - local disk or S3). Stores the file under
 * {@code app.media.storage-dir} and persists a {@link Media} row whose url points at the
 * public media base URL.
 */
@Service
public class MediaService {

    private static final Set<String> ALLOWED = Set.of(
            "image/jpeg", "image/jpg", "image/pjpeg", "image/png", "image/webp", "image/gif",
            "image/avif", "image/bmp", "application/pdf");

    /** Fallback by extension - some browsers send octet-stream/empty type (e.g. HEIC from iPhone). */
    private static final Set<String> ALLOWED_EXT = Set.of(
            ".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".bmp", ".pdf");

    /** iPhone/scanner formats that only Safari can display - published pages would show a broken image elsewhere. */
    private static final Set<String> NOT_WEB_SAFE_EXT = Set.of(".heic", ".heif", ".tif", ".tiff");

    private final MediaRepository media;
    private final AuditService audit;
    private final Path storageDir;
    private final String publicBaseUrl;

    public MediaService(MediaRepository media,
                        AuditService audit,
                        @Value("${app.media.storage-dir}") String storageDir,
                        @Value("${app.media.public-base-url}") String publicBaseUrl) {
        this.media = media;
        this.audit = audit;
        this.storageDir = Path.of(storageDir).toAbsolutePath().normalize();
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    @Transactional
    public Media upload(MultipartFile file, String alt) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "Soubor je prázdný");
        }
        String origExt = extensionOf(file.getOriginalFilename());
        String rawType = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (NOT_WEB_SAFE_EXT.contains(origExt) || rawType.matches("image/(heic|heif|tiff)")) {
            throw ApiException.badRequest("NOT_WEB_SAFE",
                    "Formát HEIC/TIFF prohlížeče (kromě Safari) nezobrazí. Ulož fotku jako JPG nebo PNG a nahraj ji znovu.");
        }
        String ct = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        boolean genericType = ct.isBlank() || ct.equals("application/octet-stream");
        if (!ALLOWED.contains(ct)
                && !(genericType && ALLOWED_EXT.contains(extensionOf(file.getOriginalFilename())))) {
            throw ApiException.badRequest("UNSUPPORTED_TYPE", "Nepodporovaný typ souboru");
        }

        String ext = extensionOf(file.getOriginalFilename());
        String filename = UUID.randomUUID() + ext;
        try {
            Files.createDirectories(storageDir);
            Path target = storageDir.resolve(filename).normalize();
            if (!target.startsWith(storageDir)) {
                throw ApiException.badRequest("INVALID_PATH", "Neplatná cesta");
            }
            try (var in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "STORAGE_ERROR", "Nepodařilo se uložit soubor");
        }

        Media m = new Media();
        m.setUrl(publicBaseUrl + "/" + filename);
        m.setAlt(alt);
        m = media.save(m);
        audit.record("upload", "Media", m.getId());
        return m;
    }

    /**
     * Stores bytes already checked and processed by the caller (family-app workout photos, re-encoded JPEG
     * without EXIF). Not audited: the uploader is an app user, not an admin.
     */
    @Transactional
    public Media storeProcessed(byte[] bytes, String ext, Integer width, Integer height) {
        String filename = UUID.randomUUID() + ext;
        try {
            Files.createDirectories(storageDir);
            Files.write(storageDir.resolve(filename).normalize(), bytes);
        } catch (IOException e) {
            throw new ApiException(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,
                    "STORAGE_ERROR", "Nepodařilo se uložit soubor");
        }
        Media m = new Media();
        m.setUrl(publicBaseUrl + "/" + filename);
        m.setWidth(width);
        m.setHeight(height);
        return media.save(m);
    }

    /** Deletes the row and its file (only a file inside the storage dir). A missing file is fine. */
    @Transactional
    public void deleteStored(String mediaId) {
        media.findById(mediaId).ifPresent(m -> {
            String url = m.getUrl() == null ? "" : m.getUrl();
            String name = url.substring(url.lastIndexOf('/') + 1);
            Path file = storageDir.resolve(name).normalize();
            if (!name.isEmpty() && file.startsWith(storageDir) && !file.equals(storageDir)) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    // the row goes anyway; an orphan file is harmless
                }
            }
            media.delete(m);
        });
    }

    private static String extensionOf(String name) {
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        return (dot >= 0 && dot < name.length() - 1) ? name.substring(dot).toLowerCase() : "";
    }
}
