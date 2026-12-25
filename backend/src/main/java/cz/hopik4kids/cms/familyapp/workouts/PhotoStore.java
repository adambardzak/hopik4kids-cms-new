package cz.hopik4kids.cms.familyapp.workouts;

import cz.hopik4kids.cms.kernel.web.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Workout photos on disk, outside the public media directory: nothing serves this directory directly, only
 * {@code WorkoutPhotoController} after checking a signed URL (docs/app-v2.md §3.7).
 */
@Component
public class PhotoStore {

    private static final Pattern NAME = Pattern.compile("^[0-9a-f-]{36}\\.jpg$");

    private final Path dir;

    public PhotoStore(@Value("${app.family.photo-dir}") String dir) {
        this.dir = Path.of(dir).toAbsolutePath().normalize();
    }

    /** Writes a processed JPEG and returns its file name. */
    public String save(byte[] jpeg) {
        String name = UUID.randomUUID() + ".jpg";
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(name), jpeg);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_ERROR", "Nepodařilo se uložit soubor");
        }
        return name;
    }

    /** The file, if the name is one this store created and it still exists. */
    public Optional<Path> find(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            return Optional.empty();
        }
        Path file = dir.resolve(name);
        return Files.isRegularFile(file) ? Optional.of(file) : Optional.empty();
    }

    /** A missing file is fine; the row goes anyway and an orphan file is harmless. */
    public void delete(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            return;
        }
        try {
            Files.deleteIfExists(dir.resolve(name));
        } catch (IOException e) {
            // see above
        }
    }
}
