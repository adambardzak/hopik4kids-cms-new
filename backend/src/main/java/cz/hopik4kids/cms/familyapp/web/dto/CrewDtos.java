package cz.hopik4kids.cms.familyapp.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** Crews ("parta", docs/family-app.md §4.11, members are profiles since docs/app-v2.md): app shapes and admin "Party". */
public final class CrewDtos {

    private CrewDtos() {
    }

    /**
     * A member profile (docs/app-v2.md §4): only nickname, avatar and kind. {@code isMine} = a profile of my
     * household; {@code points} challenge points and {@code xpThisMonth} XP this Prague calendar month.
     */
    public record CrewMember(String profileId, String nickname, String avatar, String kind,
                             @JsonProperty("isMine") boolean isMine, @JsonProperty("isOwner") boolean isOwner,
                             long points, long xpThisMonth) {
    }

    /** Members by points, highest first. {@code isOwner}: the owner profile is in my household. */
    public record Crew(String id, String name, String inviteCode, @JsonProperty("isOwner") boolean isOwner,
                       int memberCount, int maxMembers,
                       List<CrewMember> members) {
    }

    public record CrewPreview(String name, int memberCount, int maxMembers) {
    }

    public record CreateRequest(String profileId, String name) {
    }

    public record CodeRequest(String profileId, String code) {
    }

    // --- admin ---

    public record AdminCrewRow(String id, String name, String inviteCode, int memberCount, String ownerProfileId,
                               String ownerFamilyId, Instant createdAt) {
    }

    public record AdminCrewMember(String profileId, String familyId, String nickname, String avatar, String kind,
                                  @JsonProperty("isOwner") boolean isOwner, Instant joinedAt, long points,
                                  long xpThisMonth) {
    }

    public record AdminCrewDetail(String id, String name, String inviteCode, Instant createdAt, int maxMembers,
                                  List<AdminCrewMember> members) {
    }
}
