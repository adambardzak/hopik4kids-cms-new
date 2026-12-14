package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.familyapp.domain.KindergartenClass;

public record AdminClassDto(String id, String kindergartenId, String name, boolean active, long childCount) {

    public static AdminClassDto from(KindergartenClass c, long childCount) {
        return new AdminClassDto(c.getId(), c.getLocationId(), c.getName(), c.isActive(), childCount);
    }
}
