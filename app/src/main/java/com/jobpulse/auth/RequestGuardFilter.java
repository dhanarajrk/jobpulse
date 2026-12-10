package com.jobpulse.auth;

import com.jobpulse.common.ProblemResponses;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * CSRF guard for state-changing /api requests: they must carry X-Requested-By: job-finder
 * (a cross-site browser request cannot add it without a refused CORS preflight) and, when an
 * Origin header is present, it must be APP_BASE_URL. Unauthenticated requests to protected
 * paths fall through so the entry point answers 401 instead.
 */
public class RequestGuardFilter extends OncePerRequestFilter {

    static final String HEADER_VALUE = "job-finder";
    private static final Set<String> PUBLIC_PATHS = Set.of("/api/auth/refresh", "/api/auth/logout");
    private static final Set<HttpMethod> STATE_CHANGING =
            Set.of(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE);

    private final AuthProperties properties;

    public RequestGuardFilter(AuthProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!isGuarded(request)) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!HEADER_VALUE.equals(request.getHeader("X-Requested-By"))) {
            ProblemResponses.write(response, 403, "Forbidden",
                    "State-changing requests must carry the X-Requested-By header.");
            return;
        }
        String origin = request.getHeader("Origin");
        if (origin != null && !origin.equals(properties.appBaseUrl())) {
            ProblemResponses.write(response, 403, "Forbidden", "The request origin is not allowed.");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isGuarded(HttpServletRequest request) {
        HttpMethod method;
        try {
            method = HttpMethod.valueOf(request.getMethod());
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (!STATE_CHANGING.contains(method) || !request.getRequestURI().startsWith("/api/")) {
            return false;
        }
        if (PUBLIC_PATHS.contains(request.getRequestURI())) {
            return true;
        }
        // One-click unsubscribe POSTs carry no custom header; the signed token is the capability (spec 21.4).
        if ("/api/unsubscribe".equals(request.getRequestURI())) {
            return false;
        }
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
    }
}
