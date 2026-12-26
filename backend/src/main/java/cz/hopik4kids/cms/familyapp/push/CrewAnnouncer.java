package cz.hopik4kids.cms.familyapp.push;

import cz.hopik4kids.cms.familyapp.domain.AppCrew;
import cz.hopik4kids.cms.familyapp.domain.AppCrewMember;
import cz.hopik4kids.cms.familyapp.domain.AppProfile;
import cz.hopik4kids.cms.familyapp.domain.ReactionKind;
import cz.hopik4kids.cms.familyapp.domain.Workout;
import cz.hopik4kids.cms.familyapp.repository.AppCrewMemberRepository;
import cz.hopik4kids.cms.familyapp.repository.AppProfileRepository;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pushes from the crews (docs/app-v2.md §3.10): a reaction to my household's workout from someone outside it, and a
 * new member in a crew of my household. Nothing for what my own household does. One reaction push per workout and
 * reacting profile a day, so tapping reactions on and off doesn't spam (in memory: a restart may let one through).
 */
@Component
public class CrewAnnouncer {

    static final Duration REACTION_QUIET = Duration.ofDays(1);

    private final FamilyPushService push;
    private final AppCrewMemberRepository members;
    private final AppProfileRepository profiles;
    private final Map<String, Instant> lastReactionPush = new ConcurrentHashMap<>();

    public CrewAnnouncer(FamilyPushService push, AppCrewMemberRepository members, AppProfileRepository profiles) {
        this.push = push;
        this.members = members;
        this.profiles = profiles;
    }

    /** Call after a reaction was added (not when it already existed). */
    public void reacted(Workout w, AppProfile who, ReactionKind kind, Instant now) {
        if (w.getFamilyId().equals(who.getFamilyId())) {
            return;
        }
        String key = w.getId() + ":" + who.getId();
        Instant last = lastReactionPush.get(key);
        if (last != null && last.plus(REACTION_QUIET).isAfter(now)) {
            return;
        }
        lastReactionPush.put(key, now);
        if (lastReactionPush.size() > 10_000) {
            lastReactionPush.values().removeIf(t -> t.plus(REACTION_QUIET).isBefore(now));
        }
        push.notifyFamily(w.getFamilyId(), who.getNickname() + " reaguje na váš trénink",
                emoji(kind) + " " + label(w), FamilyPushService.CHANNEL_CREW, "/workout/" + w.getId());
    }

    /** Call after {@code joined} became a member; every other household in the crew hears about it. */
    public void joined(AppCrew crew, AppProfile joined) {
        Set<String> households = new LinkedHashSet<>();
        for (AppCrewMember m : members.findByCrewIdOrderByCreatedAtAscIdAsc(crew.getId())) {
            profiles.findById(m.getProfileId()).map(AppProfile::getFamilyId).ifPresent(households::add);
        }
        households.remove(joined.getFamilyId());
        for (String familyId : households) {
            push.notifyFamily(familyId, "Nový člen party " + crew.getName(),
                    joined.getNickname() + " je teď s vámi v partě.",
                    FamilyPushService.CHANNEL_CREW, "/parta/" + crew.getId());
        }
    }

    private static String emoji(ReactionKind kind) {
        return switch (kind) {
            case STRONG -> "💪";
            case FIRE -> "🔥";
            case CLAP -> "👏";
        };
    }

    /** The workout's own title, else its type in words. */
    private static String label(Workout w) {
        if (w.getTitle() != null) {
            return w.getTitle();
        }
        return switch (w.getType()) {
            case RUN -> "Běh";
            case RIDE -> "Kolo";
            case WALK -> "Procházka";
            case HIKE -> "Túra";
            case GYM -> "Posilovna";
            case OTHER -> "Trénink";
        };
    }
}
