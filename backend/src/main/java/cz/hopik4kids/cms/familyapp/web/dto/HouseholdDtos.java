package cz.hopik4kids.cms.familyapp.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

/** Adults of a household and the invite for another one (docs/app-v2.md §3.9). */
public final class HouseholdDtos {

    private HouseholdDtos() {
    }

    /** A signed-in adult of my household. The e-mail is shown only to the household itself. */
    public record Member(String id, String email, @JsonProperty("isMe") boolean isMe) {
    }

    public record Invite(String code, Instant expiresAt) {
    }

    public record JoinRequest(String code) {
    }
}
