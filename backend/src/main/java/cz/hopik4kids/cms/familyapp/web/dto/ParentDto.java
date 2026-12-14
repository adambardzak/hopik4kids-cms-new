package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.AppParent;

import java.time.Instant;

/** Mobile {@code Parent} (hopik4kids-mobile src/api/types.ts). */
public record ParentDto(String id, String email, String familyId, Instant createdAt) {

    public static ParentDto from(AppParent p) {
        return new ParentDto(p.getId(), p.getEmail(), p.getFamilyId(), p.getCreatedAt());
    }
}
