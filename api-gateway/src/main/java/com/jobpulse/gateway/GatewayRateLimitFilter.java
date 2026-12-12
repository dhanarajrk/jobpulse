package com.jobpulse.gateway;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Fixed-window limits from spec 15, counted in Redis. shortcut: fixed window, not a token bucket —
 * upgrade only if burst smoothing matters.
 * Fails open when Redis is down, except the expensive endpoints (resume upload, tailor), which
 * then fall back to an in-memory fixed-window limit in this gateway instance.
 */
public class GatewayRateLimitFilter implements GlobalFilter, Ordered {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> SKIP_PATHS = Set.of("/actuator/health", "/health", "/favicon.ico");

    private record Limit(String key, long max, long windowSeconds, boolean expensive) {
    }

    private static final class Window {
        long startEpochSec;
        long count;
    }

    private final ReactiveStringRedisTemplate redis; // nullable: tests / no-Redis fallback
    private final Map<String, Window> memory = new ConcurrentHashMap<>();
    private final Object memoryLock = new Object();

    public GatewayRateLimitFilter(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public int getOrder() {
        return -50;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (SKIP_PATHS.contains(path)) {
            return chain.filter(exchange);
        }
        List<Limit> limits = limitsFor(exchange, path);
        if (redis == null) {
            return fallback(exchange, chain, limits);
        }
        return checkRedis(exchange, chain, limits, 0)
                .onErrorResume(error -> fallback(exchange, chain, limits));
    }

    private Mono<Void> checkRedis(ServerWebExchange exchange, GatewayFilterChain chain, List<Limit> limits, int index) {
        if (index >= limits.size()) {
            return chain.filter(exchange);
        }
        Limit limit = limits.get(index);
        return redis.opsForValue().increment(limit.key())
                .flatMap(count -> {
                    Mono<Boolean> expire = count != null && count == 1
                            ? redis.expire(limit.key(), Duration.ofSeconds(limit.windowSeconds()))
                            : Mono.just(true);
                    return expire.then(Mono.just(count == null ? 0L : count));
                })
                .flatMap(count -> count > limit.max()
                        ? reject(exchange, limit)
                        : checkRedis(exchange, chain, limits, index + 1));
    }

    private Mono<Void> fallback(ServerWebExchange exchange, GatewayFilterChain chain, List<Limit> limits) {
        for (Limit limit : limits) {
            if (limit.expensive() && !memoryAllow(limit)) {
                return reject(exchange, limit);
            }
        }
        return chain.filter(exchange);
    }

    private boolean memoryAllow(Limit limit) {
        long now = System.currentTimeMillis() / 1000;
        synchronized (memoryLock) {
            Window window = memory.get(limit.key());
            if (window == null || now - window.startEpochSec >= limit.windowSeconds()) {
                window = new Window();
                window.startEpochSec = now;
                memory.put(limit.key(), window);
            }
            window.count++;
            return window.count <= limit.max();
        }
    }

    private List<Limit> limitsFor(ServerWebExchange exchange, String path) {
        List<Limit> limits = new ArrayList<>();
        Object userId = exchange.getAttribute(GatewayAuthFilter.USER_ID_ATTR);
        boolean post = HttpMethod.POST.equals(exchange.getRequest().getMethod());
        if (userId != null && !userId.toString().isBlank()) {
            String user = userId.toString();
            limits.add(new Limit("user:" + user + ":general", 60, 60, false));
            if (post && path.equals("/api/resumes")) {
                limits.add(new Limit("user:" + user + ":uploads", 5, 3600, true));
            }
            if (post && path.equals("/api/searches")) {
                limits.add(new Limit("user:" + user + ":searches", 30, 3600, false));
            }
            if (post && (path.startsWith("/api/tailored")
                    || (path.startsWith("/api/searches/") && path.endsWith("/tailor")))) {
                limits.add(new Limit("user:" + user + ":tailor", 10, 3600, true));
            }
        } else if (path.startsWith("/api/auth/")) {
            limits.add(new Limit("ip:" + clientIp(exchange) + ":auth", 20, 60, false));
        } else {
            limits.add(new Limit("ip:" + clientIp(exchange) + ":anon", 30, 60, false));
        }
        return limits;
    }

    private static String clientIp(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        return remote != null && remote.getAddress() != null ? remote.getAddress().getHostAddress() : "unknown";
    }

    private static Mono<Void> reject(ServerWebExchange exchange, Limit limit) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        response.getHeaders().set("Retry-After", String.valueOf(limit.windowSeconds()));
        try {
            String body = MAPPER.writeValueAsString(Map.of(
                    "type", "about:blank", "title", "Too Many Requests",
                    "status", HttpStatus.TOO_MANY_REQUESTS.value(), "detail", "Rate limit exceeded."));
            DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
            return response.writeWith(Mono.just(buffer));
        } catch (JsonProcessingException e) {
            return response.setComplete();
        }
    }
}
