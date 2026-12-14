package cz.hopik4kids.cms.familyapp.web.dto;

import cz.hopik4kids.cms.core.domain.Location;

/** Admin "Školky a třídy": a location with its family-app settings. */
public record AdminKindergartenDto(String id, String name, String kind, String address, String city,
                                   boolean inFamilyApp, long classCount) {

    public static AdminKindergartenDto from(Location l, long classCount) {
        return new AdminKindergartenDto(l.getId(), l.getName(), l.getKind().name().toLowerCase(),
                l.getAddress(), l.getCity(), l.isInFamilyApp(), classCount);
    }
}
