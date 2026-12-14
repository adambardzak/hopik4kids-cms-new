package cz.hopik4kids.cms.familyapp.web.dto;

/** Mobile {@code DailyActivity}. Numbers may arrive as decimals (health APIs); they are rounded. */
public record DailyActivityRequest(String date, Double steps, Double distanceMeters, String source) {
}
