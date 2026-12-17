package cz.hopik4kids.cms.familyapp.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** Crews ("parta", docs/family-app.md §4.11): app shapes and admin "Party". */
public final class CrewDtos {

    private CrewDtos() {
    }

    /** Only what crew members may see of each other's children. */
    public record CrewChild(String nickname, String avatar) {
    }

    /** {@code points}: challenge points this Prague calendar month (same as the leaderboard). */
    public record CrewMember(String familyId, @JsonProperty("isMe") boolean isMe,
                             @JsonProperty("isOwner") boolean isOwner, List<CrewChild> children, long points) {
    }

    /** Members by points, highest first. */
    public record Crew(String id, String name, String inviteCode, @JsonProperty("isOwner") boolean isOwner,
                       int memberCount, int maxMembers,
                       List<CrewMember> members) {
    }

    public record CrewPreview(String name, int memberCount, int maxMembers) {
    }

    public record CreateRequest(String name) {
    }

    public record CodeRequest(String code) {
    }

    // --- admin ---

    public record AdminCrewRow(String id, String name, String inviteCode, int memberCount, String ownerFamilyId,
                               Instant createdAt) {
    }

    public record AdminCrewMember(String familyId, @JsonProperty("isOwner") boolean isOwner, Instant joinedAt,
                                  List<CrewChild> children, long points) {
    }

    public record AdminCrewDetail(String id, String name, String inviteCode, Instant createdAt, int maxMembers,
                                  List<AdminCrewMember> members) {
    }
}
