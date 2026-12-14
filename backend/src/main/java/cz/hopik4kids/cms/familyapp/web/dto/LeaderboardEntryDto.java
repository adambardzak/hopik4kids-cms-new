package cz.hopik4kids.cms.familyapp.web.dto;

/** Mobile {@code LeaderboardEntry}. Only classes and kindergartens, never families. */
public record LeaderboardEntryDto(int rank, String scope, String id, String name, String kindergartenName,
                                  long score, int activeFamilies) {
}
