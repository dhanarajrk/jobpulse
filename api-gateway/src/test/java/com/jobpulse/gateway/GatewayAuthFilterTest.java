package com.jobpulse.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

class GatewayAuthFilterTest {

    private GatewayAuthFilter filter;
    private GatewayFilterChain chain;

    @BeforeEach
    void setUp() {
        ReactiveJwtDecoder decoder = mock(ReactiveJwtDecoder.class);
        Jwt jwt = Jwt.withTokenValue("tok").header("alg", "RS256").claim("sub", "someone").build();
        when(decoder.decode(anyString())).thenReturn(Mono.just(jwt));
        filter = new GatewayAuthFilter(decoder);
        chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.empty());
    }

    @Test
    void cookieTokenIsRelayedAsBearerAndInternalHeadersStripped() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/me")
                .cookie(new org.springframework.http.HttpCookie("access_token", "tok"))
                .header("X-Internal-Key", "sekret")
                .header("X-On-Behalf-Of", "abc")
                .build());

        filter.filter(exchange, chain).block();

        ArgumentCaptor<ServerWebExchange> captor = ArgumentCaptor.forClass(ServerWebExchange.class);
        verify(chain).filter(captor.capture());
        assertEquals("Bearer tok", captor.getValue().getRequest().getHeaders().getFirst("Authorization"));
        assertNull(captor.getValue().getRequest().getHeaders().getFirst("X-Internal-Key"));
        assertNull(captor.getValue().getRequest().getHeaders().getFirst("X-On-Behalf-Of"));
        assertEquals("someone", captor.getValue().getAttribute(GatewayAuthFilter.USER_ID_ATTR));
    }

    @Test
    void missingTokenIs401AndChainStops() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/me").build());

        filter.filter(exchange, chain).block();

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        verify(chain, never()).filter(any());
    }

    @Test
    void internalPathIs404AndChainStops() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/internal/profiles")
                .cookie(new org.springframework.http.HttpCookie("access_token", "tok")).build());

        filter.filter(exchange, chain).block();

        assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
        verify(chain, never()).filter(any());
    }
}
