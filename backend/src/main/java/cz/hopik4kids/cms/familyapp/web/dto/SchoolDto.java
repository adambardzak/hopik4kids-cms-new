package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.School;

/** Mobile {@code School}: {@code kind} kindergarten|primary, {@code street} may be null. */
public record SchoolDto(String id, String kind, String name, String street, String city) {

    public static SchoolDto from(School s) {
        return new SchoolDto(s.getId(), s.getKind().api(), s.getName(), s.getStreet(), s.getCity());
    }
}
