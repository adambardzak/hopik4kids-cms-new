package cz.hopik4kids.cms.familyapp.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** Workouts, feed, reactions and reports (docs/app-v2.md §4). Enums are lower-case in JSON. */
public final class WorkoutDtos {

    private WorkoutDtos() {
    }

    /** One workout from Apple Health / Health Connect. Numbers may come as decimals; they are rounded. */
    public record ImportItem(String externalId, String type, Instant startedAt, Instant endedAt, Double durationSec,
                             Double movingSec, Double distanceM, Double elevationGainM, Double avgHeartRate,
                             Double maxHeartRate, Double calories, String route) {
    }

    /** {@code source} healthkit|health_connect (default healthkit, decided in v2); {@code profileId}: my adult profile. */
    public record ImportRequest(String profileId, String source, List<ImportItem> items) {
    }

    public record ImportResult(int imported, int skipped) {
    }

    /** Recorded in the app; {@code participantIds} = profiles of the household. */
    public record NewWorkoutRequest(List<String> participantIds, String type, Instant startedAt, Instant endedAt,
                                    Double durationSec, Double movingSec, Double distanceM, Double elevationGainM,
                                    String route, String title) {
    }

    public record Participant(String profileId, String nickname, String avatar, String kind, int xp) {
    }

    public record Photo(String id, String url) {
    }

    public record Reactions(long strong, long fire, long clap) {
    }

    /**
     * Mobile {@code Workout}. {@code route}: full for the own household, otherwise trimmed by 300 m at both ends
     * and only when every participant is an adult (docs/app-v2.md §3.4). {@code isMine}: my household's workout.
     */
    public record Workout(String id, String type, String source, Instant startedAt, Instant endedAt, int durationSec,
                          Integer movingSec, Integer distanceM, Integer elevationGainM, Integer avgHeartRate,
                          Integer calories, String title, String route, List<Participant> participants,
                          List<Photo> photos, Reactions reactions, List<String> myReactions,
                          @JsonProperty("isMine") boolean isMine) {
    }

    /** {@code nextBefore}: {@code startedAt} of the last item, null on the last page. */
    public record WorkoutPage(List<Workout> items, Instant nextBefore) {
    }

    public record ReportRequest(String workoutId, String photoId, String reason, String note) {
    }

    // --- admin ---

    public record AdminWorkoutRow(String id, String familyId, String type, String source, Instant startedAt,
                                  int durationSec, Integer distanceM, String title, List<String> participants,
                                  int photoCount, boolean hasRoute, Instant deletedAt, Instant createdAt) {
    }

    public record AdminParticipant(String profileId, String nickname, String avatar, String kind, int xp) {
    }

    public record AdminPhoto(String id, String url, Instant removedAt) {
    }

    public record AdminReportRow(String id, String workoutId, String photoId, String photoUrl, String reason,
                                 String note, String status, Instant createdAt, Instant resolvedAt,
                                 String resolvedByName, String workoutTitle, String workoutType,
                                 Instant workoutStartedAt, String workoutFamilyId, List<String> participants) {
    }

    /** Full route (admin sees it as stored) with its bounding box {@code [minLat, minLng, maxLat, maxLng]}. */
    public record AdminWorkoutDetail(String id, String familyId, String type, String source, String externalId,
                                     Instant startedAt, Instant endedAt, int durationSec, Integer movingSec,
                                     Integer distanceM, Integer elevationGainM, Integer avgHeartRate,
                                     Integer maxHeartRate, Integer calories, String title, String route,
                                     List<Double> routeBbox, List<AdminParticipant> participants,
                                     List<AdminPhoto> photos, Reactions reactions, List<AdminReportRow> reports,
                                     Instant deletedAt, Instant createdAt) {
    }
}
