package com.shifa.oms.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.List;

/**
 * Central Spring Security configuration (design: "Auth & RBAC").
 *
 * <ul>
 *   <li>Stateless JWT authentication — no server session; the
 *       {@link JwtAuthenticationFilter} authenticates each request from its
 *       bearer token.</li>
 *   <li>Public access to the catalog/product/search endpoints, the auth
 *       endpoints, the courier/WhatsApp webhooks (HMAC-validated separately),
 *       and PWA/static assets; every other {@code /api/**} route requires
 *       authentication (Req 5.2).</li>
 *   <li>Method-level authorization via {@code @PreAuthorize} (Req 5.3, 5.4,
 *       5.5), enabled by {@link EnableMethodSecurity}.</li>
 *   <li>401 / 403 responses rendered as the standard error envelope by
 *       {@link RestAuthenticationEntryPoint} / {@link RestAccessDeniedHandler}.</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    /**
     * Extra CORS allowed origins (comma-separated), appended to the built-in
     * localhost + production origins. Lets a non-prod box (e.g. the demo at
     * {@code https://shifa-demo.weblithic.online}) permit its own domain via
     * {@code app.security.cors.extra-origins} without changing the prod default.
     */
    @Value("${app.security.cors.extra-origins:}")
    private List<String> extraCorsOrigins;

    /**
     * Whether the built-in {@code http://localhost:*} development origins are allowed. On for local
     * work, off in production (a page served from some other site on a visitor's own machine has
     * no business calling the live API with credentials).
     */
    @Value("${app.security.cors.allow-localhost:true}")
    private boolean allowLocalhostCors;

    /** BCrypt password hashing for stored credentials (Req 5.1). */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * CORS policy for local development: permits the Angular admin dev server
     * (any localhost/127.0.0.1 port) to call the API with the
     * Authorization header. Production origins should be restricted via config.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = new ArrayList<>(List.of("https://shifa.weblithic.online"));
        if (allowLocalhostCors) {
            origins.addAll(List.of("http://localhost:*", "http://127.0.0.1:*"));
        }
        if (extraCorsOrigins != null) {
            for (String o : extraCorsOrigins) {
                if (o != null && !o.isBlank()) {
                    origins.add(o.trim());
                }
            }
        }
        config.setAllowedOriginPatterns(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        // Content-Disposition carries the server's download filename; a cross-origin browser can
        // only read it when exposed.
        config.setExposedHeaders(List.of("Authorization", JwtAuthenticationFilter.SESSION_IDLE_EXPIRES_HEADER,
                "Content-Disposition"));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   JwtAuthenticationFilter jwtAuthenticationFilter,
                                                   RestAuthenticationEntryPoint authenticationEntryPoint,
                                                   RestAccessDeniedHandler accessDeniedHandler,
                                                   ObjectMapper objectMapper) throws Exception {
        http
                // Allow the Angular admin dev server to call the API cross-origin.
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                // Stateless REST API: no CSRF token, no HTTP session.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Async re-dispatches (e.g. the long-lived admin SSE stream at
                        // /api/admin/events) and error dispatches must not be re-authorized:
                        // Spring Security 6.1+ filters every dispatcher type by default, but
                        // the SecurityContext is not populated on the ASYNC re-dispatch, so
                        // the original (already authorized) request would otherwise fail with
                        // a spurious AccessDeniedException once its response is committed.
                        .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                        // Public authentication endpoints (Req 5.2): login, MFA and
                        // refresh. There is no self-registration; accounts are created
                        // by an administrator.
                        .requestMatchers("/api/auth/**").permitAll()
                        // Public customer order tracking (Req 13.4): status by order
                        // code, and the token / mobile-number lookups.
                        .requestMatchers(HttpMethod.GET, "/api/track/**").permitAll()
                        // Inbound webhooks are unauthenticated to the browser but
                        // HMAC-validated inside their handlers (courier/WhatsApp).
                        .requestMatchers("/api/webhooks/**").permitAll()
                        // PWA shell and static assets.
                        .requestMatchers(
                                "/", "/index.html", "/favicon.ico",
                                "/manifest.webmanifest", "/ngsw-worker.js", "/ngsw.json",
                                "/assets/**", "/*.js", "/*.css").permitAll()
                        // Liveness/readiness health check is public (load balancers,
                        // uptime monitors); all other actuator endpoints require auth.
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/**").authenticated()
                        // Everything else under the API requires authentication.
                        .requestMatchers("/api/**").authenticated()
                        // Non-API paths (served static shell) are open.
                        .anyRequest().permitAll())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                // No HTTP Basic / form login: authentication is bearer-token only.
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                // View-only roles (CRM_LEAD) may only read; this refuses anything else before a
                // controller is reached. Built here, not as a bean, so Boot does not also
                // register it as a plain servlet filter.
                .addFilterAfter(new ReadOnlyRoleFilter(objectMapper), JwtAuthenticationFilter.class);

        return http.build();
    }
}
