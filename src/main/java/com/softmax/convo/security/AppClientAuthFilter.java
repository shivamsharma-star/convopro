package com.softmax.convo.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class AppClientAuthFilter extends OncePerRequestFilter {

    public static final String HEADER_ORIGIN = "Origin";
    public static final String HEADER_APP_KEY = "X-Convo-App-Key";

    private final ConvoSecurityProperties securityProperties;

    public AppClientAuthFilter(ConvoSecurityProperties securityProperties) {
        this.securityProperties = securityProperties;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        String path = request.getRequestURI();
        // Public Developer API (/api/v1/**), Developer Console (/developer/**), Admin Panel (/admin/**),
        // and CORS preflights handle their own dedicated authentication (API key / convo_admins table).
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())
                || (path != null && (path.startsWith("/api/v1/")
                        || path.startsWith("/developer/")
                        || path.startsWith("/admin/")))) {
            filterChain.doFilter(request, response);
            return;
        }
        if (securityProperties.isEnabled()) {
            String origin = request.getHeader(HEADER_ORIGIN);
            String appKey = request.getHeader(HEADER_APP_KEY);
            if (!securityProperties.isValidClient(origin, appKey)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("text/plain");
                response.getWriter().write("Forbidden");
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
