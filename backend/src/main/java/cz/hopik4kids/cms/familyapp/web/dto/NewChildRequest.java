package cz.hopik4kids.cms.familyapp.web.dto;

/** Mobile {@code NewChild}. */
public record NewChildRequest(String nickname, String avatar, String kindergartenId, String classId) {
}
