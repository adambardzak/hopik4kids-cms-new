package cz.hopik4kids.cms.familyapp.web.dto;

/** Mobile {@code PointsSummary}. */
public record PointsSummaryDto(long balance, long totalEarned, long earnedToday, int dailyCap) {
}
