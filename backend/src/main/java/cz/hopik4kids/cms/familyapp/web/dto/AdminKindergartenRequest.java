package cz.hopik4kids.cms.familyapp.web.dto;

/** Partial update: null fields are left unchanged. */
public record AdminKindergartenRequest(Boolean inFamilyApp, String city) {
}
