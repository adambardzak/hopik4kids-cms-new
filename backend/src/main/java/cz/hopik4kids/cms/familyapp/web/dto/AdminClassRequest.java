package cz.hopik4kids.cms.familyapp.web.dto;

/** Create needs {@code name}; on update null fields are left unchanged. */
public record AdminClassRequest(String name, Boolean active) {
}
