package com.jobpulse.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

class GatewayCorrelationFilterTest {

    private final GatewayCorrelationFilter filter = new GatewayCorrelationFilter();

    private ArgumentCaptor<ServerWebExchange> run(MockServerWebExchange exchange) {
        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.empty());
        ArgumentCaptor<ServerWebExchange> captor = ArgumentCaptor.forClass(ServerWebExchange.class);
        filter.filter(exchange, chain).block();
        org.mockito.Mockito.verify(chain).filter(captor.capture());
        return captor;
    }

    @Test
    void generatesRequestIdWhenAbsent() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/me").build());
        String generated = run(exchange).getValue().getRequest().getHeaders()
                .getFirst(GatewayCorrelationFilter.REQUEST_ID_HEADER);
        assertNotNull(generated);
        assertNotNull(UUID.fromString(generated));
        assertEquals(generated, exchange.getResponse().getHeaders().getFirst(GatewayCorrelationFilter.REQUEST_ID_HEADER));
    }

    @Test
    void keepsProvidedRequestId() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/me")
                .header(GatewayCorrelationFilter.REQUEST_ID_HEADER, "given-1").build());
        String kept = run(exchange).getValue().getRequest().getHeaders()
                .getFirst(GatewayCorrelationFilter.REQUEST_ID_HEADER);
        assertEquals("given-1", kept);
        assertEquals("given-1", exchange.getResponse().getHeaders().getFirst(GatewayCorrelationFilter.REQUEST_ID_HEADER));
    }
}
