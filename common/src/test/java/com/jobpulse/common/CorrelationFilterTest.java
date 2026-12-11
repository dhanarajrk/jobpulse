package com.jobpulse.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class CorrelationFilterTest {

    private final CorrelationFilter filter = new CorrelationFilter();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    void providedRequestIdPropagatesToMdcAndResponse() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/me");
        request.addHeader("X-Request-Id", "req-123");

        filter.doFilter(request, response, (ServletRequest req, ServletResponse res) -> seen.set(MDC.get("requestId")));

        assertEquals("req-123", seen.get());
        assertEquals("req-123", response.getHeader("X-Request-Id"));
        assertNull(MDC.get("requestId"));
    }

    @Test
    void absentRequestIdIsGenerated() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/api/me"), response, (req, res) -> {
        });

        String generated = response.getHeader("X-Request-Id");
        assertNotNull(generated);
        assertTrue(UUID.fromString(generated) != null);
    }

    @Test
    void userIdFromUuidPrincipalOnly() throws Exception {
        UUID user = UUID.randomUUID();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user.toString(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        AtomicReference<String> seenUser = new AtomicReference<>();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/me"), new MockHttpServletResponse(),
                (req, res) -> seenUser.set(MDC.get("userId")));
        assertEquals(user.toString(), seenUser.get());
        assertNull(MDC.get("userId"));

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("internal", null,
                        List.of(new SimpleGrantedAuthority("ROLE_INTERNAL"))));
        AtomicReference<String> seenInternal = new AtomicReference<>("unset");
        filter.doFilter(new MockHttpServletRequest("GET", "/internal/profiles"), new MockHttpServletResponse(),
                (req, res) -> seenInternal.set(MDC.get("userId")));
        assertNull(seenInternal.get());
    }

    @Test
    void emailPrincipalNeverReachesUserIdMdc() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("someone@example.com", null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        AtomicReference<String> seen = new AtomicReference<>("unset");
        filter.doFilter(new MockHttpServletRequest("GET", "/api/me"), new MockHttpServletResponse(),
                (req, res) -> seen.set(MDC.get("userId")));
        assertNull(seen.get());
    }
}
