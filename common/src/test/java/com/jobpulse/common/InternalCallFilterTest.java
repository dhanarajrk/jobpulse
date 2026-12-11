package com.jobpulse.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import jakarta.servlet.FilterChain;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

class InternalCallFilterTest {

    private final InternalCallFilter filter = new InternalCallFilter("sekret");

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void validKeyWithOnBehalfOfAuthenticatesAsThatUser() throws Exception {
        UUID user = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/internal/profiles");
        request.addHeader("X-Internal-Key", "sekret");
        request.addHeader("X-On-Behalf-Of", user.toString());
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        verify(chain).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertEquals(user.toString(), auth.getPrincipal());
        String authorities = auth.getAuthorities().stream().map(Object::toString).collect(Collectors.joining(","));
        assertTrue(authorities.contains("ROLE_USER"));
        assertTrue(authorities.contains("ROLE_INTERNAL"));
    }

    @Test
    void badKeyIs401AndChainStops() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/internal/profiles");
        request.addHeader("X-Internal-Key", "wrong");
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        verify(chain, never()).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void missingKeyOnInternalIs401AndChainStops() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/internal/profiles/" + UUID.randomUUID());
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        verify(chain, never()).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void nonInternalPathPassesThroughUnauthenticated() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/me");
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        verify(chain).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
