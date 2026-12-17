package cz.hopik4kids.cms.kernel.config;

import cz.hopik4kids.cms.familyapp.security.FamilyAuthFilter;
import cz.hopik4kids.cms.familyapp.security.FamilyAuthenticationEntryPoint;
import cz.hopik4kids.cms.familyapp.web.RevenueCatWebhookController;
import cz.hopik4kids.cms.kernel.web.RegistrationKeyFilter;
import cz.hopik4kids.cms.kernel.web.RegistrationRateLimitFilter;
import cz.hopik4kids.cms.usersrbac.security.JwtAuthFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.Http403ForbiddenEntryPoint;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Security (prd §7.5): public read/registration API open; {@code /admin/**} requires a valid JWT.
 * Fine-grained role checks are enforced per-endpoint via {@code @PreAuthorize} (method security).
 * <p>
 * CORS is enabled so the public website (a separate origin) can call {@code /api/**} directly
 * from the browser for live capacity ({@code spotsTaken}) and registration submits.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final FamilyAuthFilter familyAuthFilter;
    private final RegistrationRateLimitFilter rateLimitFilter;
    private final RegistrationKeyFilter registrationKeyFilter;
    private final List<String> allowedOrigins;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter,
                          FamilyAuthFilter familyAuthFilter,
                          RegistrationRateLimitFilter rateLimitFilter,
                          RegistrationKeyFilter registrationKeyFilter,
                          @Value("${app.cors.allowed-origins:http://localhost:3000,http://localhost:3005,http://localhost:3006}") List<String> allowedOrigins) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.familyAuthFilter = familyAuthFilter;
        this.rateLimitFilter = rateLimitFilter;
        this.registrationKeyFilter = registrationKeyFilter;
        this.allowedOrigins = allowedOrigins;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/media/**").permitAll()
                        .requestMatchers("/admin/auth/**").permitAll()
                        .requestMatchers("/admin/**").authenticated()
                        // Family mobile app (docs/family-app.md §5): own opaque tokens, never admin JWTs.
                        .requestMatchers("/app/api/auth/**").permitAll()
                        // RevenueCat → server; its own shared secret, checked in the controller.
                        .requestMatchers(HttpMethod.POST, RevenueCatWebhookController.PATH).permitAll()
                        .requestMatchers("/app/api/**").hasAuthority("ROLE_FAMILY")
                        .anyRequest().permitAll())
                // 401 JSON for the app; everything else keeps the previous default (403).
                .exceptionHandling(eh -> eh
                        .defaultAuthenticationEntryPointFor(
                                new FamilyAuthenticationEntryPoint(), new AntPathRequestMatcher("/app/api/**"))
                        .defaultAuthenticationEntryPointFor(
                                new Http403ForbiddenEntryPoint(), AnyRequestMatcher.INSTANCE))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(familyAuthFilter, JwtAuthFilter.class)
                .addFilterBefore(rateLimitFilter, JwtAuthFilter.class)
                // Shared-secret gate on the registration write endpoint (runs first).
                .addFilterBefore(registrationKeyFilter, RegistrationRateLimitFilter.class);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // Public API + media are cross-origin (website). Admin API is same-origin via the Next BFF.
        source.registerCorsConfiguration("/api/**", config);
        source.registerCorsConfiguration("/media/**", config);
        return source;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
