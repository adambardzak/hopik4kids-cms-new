package cz.hopik4kids.cms.familyapp.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Mobile {@code LeaderboardEntry}: a school (school scope) or a crew member family (crew scope).
 * {@code subtitle} = the school's street, null for crew members.
 */
public record LeaderboardEntryDto(int rank, String id, String name, String subtitle, long score, int activeFamilies,
                                  @JsonProperty("isMine") boolean isMine) {
}
