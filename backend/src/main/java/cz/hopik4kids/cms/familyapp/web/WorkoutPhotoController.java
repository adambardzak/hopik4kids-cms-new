package cz.hopik4kids.cms.familyapp.web;

import cz.hopik4kids.cms.familyapp.service.WorkoutService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Workout photos behind signed URLs (docs/app-v2.md §3.7). No session: the signature is the permission, so the
 * app's image component and the admin's {@code <img>} load them like any other image. Anything wrong is 404.
 */
@RestController
public class WorkoutPhotoController {

    public static final String PATH = "/app/photos";

    private final WorkoutService workouts;

    public WorkoutPhotoController(WorkoutService workouts) {
        this.workouts = workouts;
    }

    @GetMapping(PATH + "/{file}")
    public ResponseEntity<Resource> photo(@PathVariable String file, @RequestParam(name = "e", required = false) Long e,
                                          @RequestParam(name = "a", required = false) String a,
                                          @RequestParam(name = "s", required = false) String s) {
        if (!file.endsWith(".jpg") || e == null) {
            return ResponseEntity.notFound().build();
        }
        String id = file.substring(0, file.length() - ".jpg".length());
        return workouts.photoFile(id, e, "1".equals(a), s)
                .<ResponseEntity<Resource>>map(path -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        // private: no shared cache keeps a copy after the photo is removed
                        .cacheControl(CacheControl.maxAge(Duration.ofHours(6)).cachePrivate())
                        .body(new FileSystemResource(path)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
