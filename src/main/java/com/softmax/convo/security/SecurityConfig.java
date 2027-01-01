package com.softmax.convo.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final AppClientAuthFilter appClientAuthFilter;
    private final ConvoSecurityProperties securityProperties;

    public SecurityConfig(
            AppClientAuthFilter appClientAuthFilter,
            ConvoSecurityProperties securityProperties
    ) {
        this.appClientAuthFilter = appClientAuthFilter;
        this.securityProperties = securityProperties;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .referrerPolicy(rp -> rp.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .cacheControl(Customizer.withDefaults())
                        .httpStrictTransportSecurity(hsts -> hsts
                                .includeSubDomains(true)
                                .maxAgeInSeconds(31536000)
                        )
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> res.sendError(HttpServletResponse.SC_FORBIDDEN))
                        .accessDeniedHandler((req, res, e) -> res.sendError(HttpServletResponse.SC_FORBIDDEN))
                )
                .authorizeHttpRequests(auth -> auth
                        // Explicit block on test-only email login endpoint
                        .requestMatchers("/auth/login").denyAll()

                        // Allowed Flutter app REST endpoints (method + exact path locked)
                        .requestMatchers(HttpMethod.POST, "/auth/firebase-login", "/auth/logout").permitAll()
                        .requestMatchers(HttpMethod.POST, "/devices/register", "/devices/deactivate").permitAll()
                        .requestMatchers(HttpMethod.POST, "/users", "/users/{id:\\d+}/hidden-password/set", "/users/{id:\\d+}/hidden-password/verify", "/users/{id:\\d+}/hidden-password/reset").permitAll()
                        .requestMatchers(HttpMethod.POST, "/reports").permitAll()
                        .requestMatchers(HttpMethod.POST, "/messages/ack-delivered", "/messages/ack-seen-notification", "/messages/send").permitAll()
                        .requestMatchers(HttpMethod.GET, "/users/check-username", "/users/check-email", "/users/search", "/users/batch", "/users/{id:\\d+}").permitAll()

                        // Group management endpoints
                        .requestMatchers(HttpMethod.POST, "/groups", "/groups/add-members", "/groups/remove-member", "/groups/update", "/groups/transfer-admin", "/groups/promote-admin", "/groups/demote-admin", "/groups/join", "/groups/join-requests/approve", "/groups/join-requests/reject", "/groups/regenerate-code", "/groups/delete").permitAll()
                        .requestMatchers(HttpMethod.GET, "/groups/user", "/groups/detail", "/groups/join-requests").permitAll()

                        // Workspace management endpoints
                        .requestMatchers(HttpMethod.POST, "/workspaces", "/workspaces/update", "/workspaces/add-admin", "/workspaces/remove-admin", "/workspaces/delete").permitAll()
                        .requestMatchers(HttpMethod.GET, "/workspaces/check-code", "/workspaces/user", "/workspaces/batch", "/workspaces/search", "/workspaces/{id:\\d+}").permitAll()

                        // Public Developer API (/api/v1/** — auth via Bearer ck_live_... / X-API-Key)
                        .requestMatchers(HttpMethod.OPTIONS, "/api/v1/**", "/developer/**", "/admin/**").permitAll()
                        .requestMatchers("/api/v1/**").permitAll()
                        .requestMatchers("/developer/**").permitAll()
                        .requestMatchers("/admin/**").permitAll()

                        // Health check only (all other actuator endpoints denied)
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()

                        // WebSocket handshake (validated by AppClientAuthFilter + ChatWebSocketHandshakeInterceptor)
                        .requestMatchers(HttpMethod.GET, "/ws/chat").permitAll()

                        // Default deny everything else
                        .anyRequest().denyAll()
                )
                .addFilterBefore(appClientAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        if (securityProperties.isEnabled()
                && securityProperties.getAllowedOrigin() != null
                && !securityProperties.getAllowedOrigin().isBlank()) {
            config.setAllowedOrigins(List.of(securityProperties.getAllowedOrigin().trim()));
        } else {
            config.setAllowedOriginPatterns(List.of("http://localhost:*", "http://10.0.2.2:*"));
        }
        config.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        config.setAllowedHeaders(List.of("Content-Type", "Accept", "Origin", "Authorization", "X-API-Key", "X-Convo-App-Key"));
        config.setAllowCredentials(false);
        config.setMaxAge(3600L);

        CorsConfiguration publicApi = new CorsConfiguration();
        publicApi.setAllowedOriginPatterns(List.of("*"));
        publicApi.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        publicApi.setAllowedHeaders(List.of("Content-Type", "Accept", "Origin", "Authorization", "X-API-Key", "X-Admin-User-Id", "X-Admin-User-Uuid"));
        publicApi.setAllowCredentials(false);
        publicApi.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/**", publicApi);
        source.registerCorsConfiguration("/developer/**", publicApi);
        source.registerCorsConfiguration("/admin/**", publicApi);
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
