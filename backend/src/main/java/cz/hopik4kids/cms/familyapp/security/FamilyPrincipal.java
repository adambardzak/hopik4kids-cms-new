package cz.hopik4kids.cms.familyapp.security;

import java.security.Principal;

/**
 * Authenticated family-app parent (set by {@link FamilyAuthFilter}). Never an admin user:
 * carries only {@code ROLE_FAMILY} and exists only on {@code /app/api/**}.
 */
public record FamilyPrincipal(String parentId, String familyId, String sessionId) implements Principal {

    public static final String ROLE = "ROLE_FAMILY";

    @Override
    public String getName() {
        return parentId;
    }
}
