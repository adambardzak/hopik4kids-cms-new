package cz.hopik4kids.cms.familyapp.web.dto;

/** Mobile {@code Child}: nickname, avatar and school only; {@code schoolId}/{@code school} null = no school. */
public record ChildDto(String id, String familyId, String nickname, String avatar, String schoolId, SchoolDto school) {
}
