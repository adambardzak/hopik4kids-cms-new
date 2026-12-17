package cz.hopik4kids.cms.familyapp.web.dto;

/** Mobile {@code City}: {@code id} is the stable city key, {@code district} the okres (tells same-named villages apart). */
public record CityDto(String id, String name, String district, int schoolCount) {
}
