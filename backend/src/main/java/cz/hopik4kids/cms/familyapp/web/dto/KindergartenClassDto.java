package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.KindergartenClass;

/** Mobile {@code KindergartenClass}. */
public record KindergartenClassDto(String id, String kindergartenId, String name) {

    public static KindergartenClassDto from(KindergartenClass c) {
        return new KindergartenClassDto(c.getId(), c.getLocationId(), c.getName());
    }
}
