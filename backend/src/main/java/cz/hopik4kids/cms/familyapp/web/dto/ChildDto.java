package cz.hopik4kids.cms.familyapp.web.dto;

/** Mobile {@code Child}: nickname, avatar and class only. */
public record ChildDto(String id, String familyId, String nickname, String avatar,
                       String kindergartenId, String classId) {
}
