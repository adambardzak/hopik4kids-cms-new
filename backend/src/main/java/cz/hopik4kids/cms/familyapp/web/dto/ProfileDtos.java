package cz.hopik4kids.cms.familyapp.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/** Profiles and the wardrobe (docs/app-v2.md §4). Enums are lower-case in JSON. */
public final class ProfileDtos {

    private ProfileDtos() {
    }

    /**
     * Mobile {@code Profile}. {@code isMine}: the signed-in parent's own adult profile. {@code nextLevelXp}: XP at
     * which the next level starts. {@code outfit}: slot → item key, only slots with something on.
     */
    public record Profile(String id, String kind, String nickname, String avatar, @JsonProperty("isMine") boolean isMine,
                          String schoolId, SchoolDto school, int xp, int level, int nextLevelXp,
                          Map<String, String> outfit) {
    }

    /** {@code kind} adult|kindergarten|school; {@code schoolId} optional for children, null for adults. */
    public record ProfileRequest(String kind, String nickname, String avatar, String schoolId) {
    }

    /** {@code slot} hat|glasses|scarf|shirt|shoes|color; {@code itemKey} null takes the slot off. */
    public record OutfitRequest(String slot, String itemKey) {
    }

    public record WardrobeItem(String key, String slot, String name, int unlockLevel) {
    }

    public record Wardrobe(List<WardrobeItem> items) {
    }

    /** Body of the v1 endpoints that gained a profile (crews, redeem, manual challenge, reactions). */
    public record ProfileRef(String profileId) {
    }
}
