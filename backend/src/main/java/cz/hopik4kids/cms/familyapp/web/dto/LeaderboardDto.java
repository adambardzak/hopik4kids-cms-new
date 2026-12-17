package cz.hopik4kids.cms.familyapp.web.dto;

import java.util.List;

/** Mobile {@code Leaderboard}: {@code title} = crew name or city name, null (with no entries) when there is none. */
public record LeaderboardDto(String scope, String title, List<LeaderboardEntryDto> entries) {
}
