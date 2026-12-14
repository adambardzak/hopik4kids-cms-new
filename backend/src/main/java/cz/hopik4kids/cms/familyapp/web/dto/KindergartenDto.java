package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.core.domain.Location;

/** Mobile {@code Kindergarten}. */
public record KindergartenDto(String id, String name, String city) {

    public static KindergartenDto from(Location l) {
        return new KindergartenDto(l.getId(), l.getName(), l.getCity() == null ? "" : l.getCity());
    }
}
