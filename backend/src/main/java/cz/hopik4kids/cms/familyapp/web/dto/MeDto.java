package cz.hopik4kids.cms.familyapp.web.dto;

import java.util.List;

/** Mobile {@code Me}. */
public record MeDto(ParentDto parent, FamilyDto family, List<ChildDto> children) {
}
