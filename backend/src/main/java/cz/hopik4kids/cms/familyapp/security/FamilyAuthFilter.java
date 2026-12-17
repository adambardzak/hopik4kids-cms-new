package cz.hopik4kids.cms.familyapp.security;

import cz.hopik4kids.cms.familyapp.web.RevenueCatWebhookController;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Authenticates the family mobile app by its opaque session token (docs/family-app.md §5).
 * Runs only on {@code /app/api/**} except {@code /app/api/auth/**} and the RevenueCat webhook.
 * Admin JWTs are never accepted here (and {@code JwtAuthFilter} skips {@code /app/api/**}), so the two
 * token kinds can't be swapped.
 */
@Component
public class FamilyAuthFilter extends OncePerRequestFilter {

    private final FamilySessionService sessions;

    public FamilyAuthFilter(FamilySessionService sessions) {
        this.sessions = sessions;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !path.startsWith("/app/api/") || path.startsWith("/app/api/auth/")
                || path.equals(RevenueCatWebhookController.PATH);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        String token = bearer(request);
        if (token != null) {
            sessions.authenticate(token).ifPresent(principal -> {
                var auth = new UsernamePasswordAuthenticationToken(
                        principal, null, List.of(new SimpleGrantedAuthority(FamilyPrincipal.ROLE)));
                SecurityContextHolder.getContext().setAuthentication(auth);
            });
        }
        chain.doFilter(request, response);
    }

    public static String bearer(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        return header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
    }
}
