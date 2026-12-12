package com.jobpulse.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

/** B2/spec 15 limits: 429 problem responses; fail open when Redis is down except expensive endpoints. */
class GatewayRateLimitFilterTest {

    private final AtomicInteger chainCalls = new AtomicInteger();

    private GatewayFilterChain countingChain() {
        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenAnswer(invocation -> {
            chainCalls.incrementAndGet();
            return Mono.empty();
        });
        return chain;
    }

    private MockServerWebExchange exchange(HttpMethod method, String path, boolean authed) {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.method(method, path).build());
        if (authed) {
            exchange.getAttributes().put(GatewayAuthFilter.USER_ID_ATTR, UUID.randomUUID().toString());
        }
        return exchange;
    }

    @Test
    void uploadsOverFivePerHourIs429WithRedisDown() {
        ReactiveStringRedisTemplate redis = failingRedis();
        GatewayRateLimitFilter filter = new GatewayRateLimitFilter(redis);
        GatewayFilterChain chain = countingChain();
        String user = UUID.randomUUID().toString();
        MockServerWebExchange last = null;
        for (int i = 0; i < 6; i++) {
            last = exchange(HttpMethod.POST, "/api/resumes", true);
            last.getAttributes().put(GatewayAuthFilter.USER_ID_ATTR, user);
            filter.filter(last, chain).block();
        }
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, last.getResponse().getStatusCode());
        assertEquals(5, chainCalls.get());
    }

    @Test
    void tailorOverTenPerHourIs429WithRedisDown() {
        GatewayRateLimitFilter filter = new GatewayRateLimitFilter(failingRedis());
        GatewayFilterChain chain = countingChain();
        String user = UUID.randomUUID().toString();
        String path = "/api/searches/" + UUID.randomUUID() + "/jobs/job-1/tailor";
        MockServerWebExchange last = null;
        for (int i = 0; i < 11; i++) {
            last = exchange(HttpMethod.POST, path, true);
            last.getAttributes().put(GatewayAuthFilter.USER_ID_ATTR, user);
            filter.filter(last, chain).block();
        }
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, last.getResponse().getStatusCode());
        assertEquals(10, chainCalls.get());
    }

    @Test
    void failOpenForGeneralLimitWhenRedisDown() {
        GatewayRateLimitFilter filter = new GatewayRateLimitFilter(null);
        GatewayFilterChain chain = countingChain();
        // Null redis = down: general (non-expensive) limit fails open.
        for (int i = 0; i < 65; i++) {
            filter.filter(exchange(HttpMethod.GET, "/api/me", true), chain).block();
        }
        assertEquals(65, chainCalls.get());
    }

    @Test
    void redisCountOverGeneralLimitIs429() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenReturn(Mono.just(61L));
        when(redis.expire(anyString(), any(Duration.class))).thenReturn(Mono.just(true));
        GatewayRateLimitFilter filter = new GatewayRateLimitFilter(redis);

        MockServerWebExchange exchange = exchange(HttpMethod.GET, "/api/me", true);
        filter.filter(exchange, countingChain()).block();

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, exchange.getResponse().getStatusCode());
        assertEquals(0, chainCalls.get());
    }

    @SuppressWarnings("unchecked")
    private ReactiveStringRedisTemplate failingRedis() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenReturn(Mono.error(new RuntimeException("redis down")));
        return redis;
    }
}
