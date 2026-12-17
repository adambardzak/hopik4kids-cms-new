package cz.hopik4kids.cms.familyapp.web.dto;

/** Mobile {@code NewChild}, also the body of {@code PUT /app/api/me/children/{id}}. {@code schoolId} null = no school. */
public record NewChildRequest(String nickname, String avatar, String schoolId) {
}
