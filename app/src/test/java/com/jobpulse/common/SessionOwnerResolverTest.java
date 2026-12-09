package com.jobpulse.common;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SessionOwnerResolverTest {

    @Test
    void reusesOwnerFromCookie() {
        UUID ownerId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(SessionOwnerResolver.COOKIE_NAME, ownerId.toString()));
        MockHttpServletResponse response = new MockHttpServletResponse();

        UUID resolved = new SessionOwnerResolver(request, response).currentOwnerId();

        assertThat(resolved).isEqualTo(ownerId);
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    void issuesHttpOnlyCookieForNewVisitor() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        UUID resolved = new SessionOwnerResolver(request, response).currentOwnerId();

        String setCookie = response.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(resolved).isNotNull();
        assertThat(setCookie).contains(SessionOwnerResolver.COOKIE_NAME + "=" + resolved);
        assertThat(setCookie).contains("HttpOnly").contains("Secure");
    }

    @Test
    void replacesInvalidCookieValue() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(SessionOwnerResolver.COOKIE_NAME, "not-a-uuid"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        UUID resolved = new SessionOwnerResolver(request, response).currentOwnerId();

        assertThat(resolved).isNotNull();
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).contains(resolved.toString());
    }
}
