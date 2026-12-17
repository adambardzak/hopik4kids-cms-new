package cz.hopik4kids.cms.familyapp.service;

import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ProfileKind;
import cz.hopik4kids.cms.familyapp.domain.ReactionKind;
import cz.hopik4kids.cms.familyapp.domain.Workout;
import cz.hopik4kids.cms.familyapp.domain.WorkoutParticipant;
import cz.hopik4kids.cms.familyapp.domain.WorkoutPhoto;
import cz.hopik4kids.cms.familyapp.domain.WorkoutReaction;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutParticipantRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutPhotoRepository;
import cz.hopik4kids.cms.familyapp.repository.WorkoutReactionRepository;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Participant;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Photo;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Reactions;
import cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.WorkoutPage;
import cz.hopik4kids.cms.familyapp.workouts.RoutePrivacy;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Turns workouts into the app's {@code Workout} for one reader (household), loading participants, photos and
 * reactions for a whole page at once. Privacy rules live here: the own household gets the full route, others
 * the route trimmed by 300 m at both ends and only when every participant is an adult (docs/app-v2.md §3.4,
 * a child's route stays in the household); photos an admin removed are gone for everyone.
 */
@Component
public class WorkoutViews {

    private final WorkoutParticipantRepository participants;
    private final WorkoutPhotoRepository photos;
    private final WorkoutReactionRepository reactions;
    private final AppProfileRepository profiles;
    private final MediaUrls mediaUrls;

    public WorkoutViews(WorkoutParticipantRepository participants, WorkoutPhotoRepository photos,
                        WorkoutReactionRepository reactions, AppProfileRepository profiles, MediaUrls mediaUrls) {
        this.participants = participants;
        this.photos = photos;
        this.reactions = reactions;
        this.profiles = profiles;
        this.mediaUrls = mediaUrls;
    }

    /** {@code nextBefore} = start of the last item when the page is full. */
    public WorkoutPage page(List<Workout> list, String familyId, String reactingProfileId, int pageSize) {
        List<cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Workout> items = many(list, familyId, reactingProfileId);
        return new WorkoutPage(items, list.size() >= pageSize ? list.get(list.size() - 1).getStartedAt() : null);
    }

    public cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Workout one(Workout w, String familyId,
                                                                      String reactingProfileId) {
        return many(List.of(w), familyId, reactingProfileId).get(0);
    }

    /** {@code myReactions}: reactions by any profile of the reader's household (or just {@code reactingProfileId}). */
    public List<cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Workout> many(List<Workout> list, String familyId,
                                                                             String reactingProfileId) {
        if (list.isEmpty()) {
            return List.of();
        }
        List<String> ids = list.stream().map(Workout::getId).toList();
        Map<String, List<WorkoutParticipant>> parts = participants.findByWorkoutIdIn(ids).stream()
                .sorted(Comparator.comparing(WorkoutParticipant::getCreatedAt).thenComparing(WorkoutParticipant::getId))
                .collect(Collectors.groupingBy(WorkoutParticipant::getWorkoutId));
        Map<String, AppProfile> byId = profiles.findAllById(parts.values().stream().flatMap(List::stream)
                        .map(WorkoutParticipant::getProfileId).distinct().toList()).stream()
                .collect(Collectors.toMap(AppProfile::getId, Function.identity()));
        Map<String, List<WorkoutPhoto>> pics = photos.findByWorkoutIdIn(ids).stream()
                .filter(x -> x.getRemovedAt() == null)
                .sorted(Comparator.comparingInt(WorkoutPhoto::getPosition).thenComparing(WorkoutPhoto::getId))
                .collect(Collectors.groupingBy(WorkoutPhoto::getWorkoutId));
        Set<String> household = profiles.findByFamilyIdOrderByCreatedAtAscIdAsc(familyId).stream()
                .map(AppProfile::getId).collect(Collectors.toSet());
        Map<String, List<WorkoutReaction>> reacts = reactions.findByWorkoutIdIn(ids).stream()
                .collect(Collectors.groupingBy(WorkoutReaction::getWorkoutId));

        List<cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Workout> out = new ArrayList<>();
        for (Workout w : list) {
            boolean mine = w.getFamilyId().equals(familyId);
            List<Participant> who = new ArrayList<>();
            boolean allAdults = true;
            for (WorkoutParticipant wp : parts.getOrDefault(w.getId(), List.of())) {
                AppProfile pr = byId.get(wp.getProfileId());
                if (pr == null) {
                    continue;
                }
                allAdults &= pr.getKind() == ProfileKind.ADULT;
                who.add(new Participant(pr.getId(), pr.getNickname(), pr.getAvatar(), pr.getKind().api(), wp.getXpAwarded()));
            }
            String route = mine ? w.getRoute() : allAdults && !who.isEmpty() ? RoutePrivacy.trimmed(w.getRoute()) : null;
            List<Photo> photoDtos = pics.getOrDefault(w.getId(), List.of()).stream()
                    .map(x -> new Photo(x.getId(), mediaUrls.url(x.getMediaId()))).toList();
            Map<ReactionKind, Long> counts = new HashMap<>();
            Set<ReactionKind> my = EnumSet.noneOf(ReactionKind.class);
            for (WorkoutReaction r : reacts.getOrDefault(w.getId(), List.of())) {
                counts.merge(r.getKind(), 1L, Long::sum);
                if (reactingProfileId != null ? reactingProfileId.equals(r.getProfileId()) : household.contains(r.getProfileId())) {
                    my.add(r.getKind());
                }
            }
            out.add(new cz.hopik4kids.cms.familyapp.web.dto.WorkoutDtos.Workout(w.getId(), w.getType().api(),
                    w.getSource().api(), w.getStartedAt(), w.getEndedAt(), w.getDurationSec(), w.getMovingSec(),
                    w.getDistanceM(), w.getElevationGainM(), w.getAvgHeartRate(), w.getCalories(), w.getTitle(), route,
                    who, photoDtos, new Reactions(counts.getOrDefault(ReactionKind.STRONG, 0L),
                    counts.getOrDefault(ReactionKind.FIRE, 0L), counts.getOrDefault(ReactionKind.CLAP, 0L)),
                    my.stream().map(ReactionKind::api).toList(), mine));
        }
        return out;
    }

    public String mediaUrl(String mediaId) {
        return mediaUrls.url(mediaId);
    }
}
