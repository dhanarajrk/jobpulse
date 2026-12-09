package com.jobpulse.common;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Anonymous owner: a UUID kept in an httpOnly cookie. The cookie lives 24 hours,
 * matching the pre-login profile retention in section 12.
 */
@Component
public class SessionOwnerResolver implements OwnerResolver {

    static final String COOKIE_NAME = "owner_id";
    private static final Duration COOKIE_MAX_AGE = Duration.ofHours(24);

    private final HttpServletRequest request;
    private final HttpServletResponse response;

    public SessionOwnerResolver(HttpServletRequest request, HttpServletResponse response) {
        this.request = request;
        this.response = response;
    }

    @Override
    public UUID currentOwnerId() {
        String value = cookieValue();
        if (value != null) {
            try {
                return UUID.fromString(value);
            } catch (IllegalArgumentException ignored) {
                // fall through and issue a fresh id
            }
        }
        UUID ownerId = UUID.randomUUID();
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, ownerId.toString())
                .httpOnly(true)
                .secure(true)
                .path("/")
                .sameSite("Lax")
                .maxAge(COOKIE_MAX_AGE)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return ownerId;
    }

    private String cookieValue() {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
