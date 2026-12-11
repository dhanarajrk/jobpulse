package com.jobpulse.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates /internal/** calls between services (spec 05/20.4): a shared X-Internal-Key
 * proves the caller is another service, and X-On-Behalf-Of names the user the call acts for,
 * which becomes the principal so OwnerResolver keeps working. Requests without internal
 * headers pass through untouched (a forwarded Bearer token may still authenticate them).
 */
public class InternalCallFilter extends OncePerRequestFilter {

    private final String internalKey;

    public InternalCallFilter(String internalKey) {
        this.internalKey = internalKey == null ? "" : internalKey;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!request.getRequestURI().startsWith("/internal/")) {
            filterChain.doFilter(request, response);
            return;
        }
        String presentedKey = request.getHeader(InternalAuth.KEY_HEADER);
        String onBehalf = request.getHeader(InternalAuth.ON_BEHALF_HEADER);
        if (presentedKey == null && onBehalf == null) {
            filterChain.doFilter(request, response);
            return;
        }
        boolean keyOk = !internalKey.isBlank() && presentedKey != null
                && MessageDigest.isEqual(internalKey.getBytes(StandardCharsets.UTF_8),
                        presentedKey.getBytes(StandardCharsets.UTF_8));
        if (!keyOk) {
            ProblemResponses.write(response, 401, "Unauthorized", "Invalid internal key.");
            return;
        }
        UUID userId = parseUuid(onBehalf);
        if (onBehalf != null && userId == null) {
            ProblemResponses.write(response, 401, "Unauthorized", "Invalid X-On-Behalf-Of header.");
            return;
        }
        if (userId != null) {
            var authority = List.of(new SimpleGrantedAuthority("ROLE_USER"),
                    new SimpleGrantedAuthority("ROLE_INTERNAL"));
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(userId.toString(), null, authority));
        } else {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "internal", null, List.of(new SimpleGrantedAuthority("ROLE_INTERNAL"))));
        }
        filterChain.doFilter(request, response);
    }

    private static UUID parseUuid(String value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
