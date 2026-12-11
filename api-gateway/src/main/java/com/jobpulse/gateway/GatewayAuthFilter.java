package com.jobpulse.gateway;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Validates the access token (cookie or Bearer) at the edge and relays it as a Bearer header (spec 20.4).
 * Internal headers from outside are always stripped; /internal/** is never routed through the gateway.
 */
public class GatewayAuthFilter implements GlobalFilter, Ordered {

    /** Exchange attribute carrying the validated token subject (user UUID) for later filters. */
    public static final String USER_ID_ATTR = "jobpulse.userId";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> PUBLIC_PATHS = Set.of(
            "/api/auth/login/google", "/api/auth/callback/google", "/api/auth/refresh", "/api/auth/logout",
            "/api/unsubscribe", "/actuator/health", "/health", "/dev/login", "/favicon.ico");

    private final ReactiveJwtDecoder decoder;

    public GatewayAuthFilter(ReactiveJwtDecoder decoder) {
        this.decoder = decoder;
    }

    @Override
    public int getOrder() {
        return -100;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        ServerHttpRequest stripped = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove("X-Internal-Key");
                    headers.remove("X-On-Behalf-Of");
                })
                .build();
        ServerWebExchange cleaned = exchange.mutate().request(stripped).build();
        if (path.startsWith("/internal/") || path.equals("/internal")) {
            return reject(cleaned, HttpStatus.NOT_FOUND, "Not Found", "Internal endpoints are not exposed.");
        }
        if (PUBLIC_PATHS.contains(path) || path.startsWith("/actuator/health")
                || path.equals("/actuator/prometheus")) {
            return chain.filter(cleaned);
        }
        String token = token(cleaned);
        if (token == null || token.isBlank()) {
            return reject(cleaned, HttpStatus.UNAUTHORIZED, "Unauthorized", "Missing access token.");
        }
        return decoder.decode(token)
                .flatMap(jwt -> chain.filter(relay(cleaned, token, jwt.getSubject())))
                .onErrorResume(error -> reject(cleaned, HttpStatus.UNAUTHORIZED, "Unauthorized", "Invalid access token."));
    }

    private static String token(ServerWebExchange exchange) {
        var cookie = exchange.getRequest().getCookies().getFirst("access_token");
        if (cookie != null && !cookie.getValue().isBlank()) {
            return cookie.getValue();
        }
        String authorization = exchange.getRequest().getHeaders().getFirst("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            return authorization.substring("Bearer ".length());
        }
        return null;
    }

    private static ServerWebExchange relay(ServerWebExchange exchange, String token, String userId) {
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> headers.set("Authorization", "Bearer " + token))
                .build();
        ServerWebExchange relayed = exchange.mutate().request(request).build();
        if (userId != null && !userId.isBlank()) {
            relayed.getAttributes().put(USER_ID_ATTR, userId);
        }
        return relayed;
    }

    private static Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String title, String detail) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        try {
            String body = MAPPER.writeValueAsString(java.util.Map.of(
                    "type", "about:blank", "title", title, "status", status.value(), "detail", detail));
            DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
            return response.writeWith(Mono.just(buffer));
        } catch (JsonProcessingException e) {
            return response.setComplete();
        }
    }
}
