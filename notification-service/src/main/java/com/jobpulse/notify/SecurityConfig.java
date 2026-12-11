package com.jobpulse.notify;

import com.jobpulse.common.InternalCallFilter;
import com.jobpulse.common.JwtDecoders;
import com.jobpulse.common.ProblemResponses;
import com.jobpulse.common.RequestGuardFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

/**
 * Every service validates the JWT itself (spec 20.4): signature against auth-service's JWKS,
 * issuer, audience and expiry. /internal/** calls authenticate with X-Internal-Key instead.
 * CORS is the gateway's job; the browser only ever talks to the gateway.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final String issuer;
    private final String audience;
    private final String jwksUri;
    private final String publicKeyPath;
    private final String appBaseUrl;
    private final String internalKey;

    public SecurityConfig(
            @Value("${jobpulse.auth.issuer:jobpulse}") String issuer,
            @Value("${jobpulse.auth.audience:job-finder}") String audience,
            @Value("${jobpulse.auth.jwks-uri:http://auth-service:8085/.well-known/jwks.json}") String jwksUri,
            @Value("${jobpulse.auth.public-key-path:}") String publicKeyPath,
            @Value("${jobpulse.auth.app-base-url:http://localhost:5173}") String appBaseUrl,
            @Value("${jobpulse.internal-key:${INTERNAL_API_KEY:}}") String internalKey) {
        this.issuer = issuer;
        this.audience = audience;
        this.jwksUri = jwksUri;
        this.publicKeyPath = publicKeyPath;
        this.appBaseUrl = appBaseUrl;
        this.internalKey = internalKey;
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        return JwtDecoders.create(jwksUri, publicKeyPath, issuer, audience);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus", "/health", "/error").permitAll()
                        // springdoc UI/API docs: internal-only (Caddy/gateway never route these paths, spec 22.1)
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/api/unsubscribe").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(resource -> resource.jwt(jwt -> jwt.decoder(jwtDecoder())))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) ->
                                ProblemResponses.write(response, 401, "Unauthorized",
                                        "A valid sign-in is required."))
                        .accessDeniedHandler((request, response, exception) ->
                                ProblemResponses.write(response, 403, "Forbidden",
                                        "This request is not allowed.")))
                .addFilterBefore(new InternalCallFilter(internalKey), AuthorizationFilter.class)
                .addFilterBefore(new RequestGuardFilter(appBaseUrl), AuthorizationFilter.class);
        return http.build();
    }
}
