package com.jobpulse.gateway;

import com.jobpulse.common.RsaKeys;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

@Configuration
public class GatewayConfig {

    @Bean
    ReactiveJwtDecoder reactiveJwtDecoder(
            @Value("${jobpulse.auth.jwks-uri:http://auth-service:8085/.well-known/jwks.json}") String jwksUri,
            @Value("${jobpulse.auth.public-key-path:}") String publicKeyPath,
            @Value("${jobpulse.auth.issuer:jobpulse}") String issuer,
            @Value("${jobpulse.auth.audience:job-finder}") String audience) {
        NimbusReactiveJwtDecoder decoder;
        if (publicKeyPath != null && !publicKeyPath.isBlank()) {
            try {
                decoder = NimbusReactiveJwtDecoder.withPublicKey(RsaKeys.parsePublic(Path.of(publicKeyPath))).build();
            } catch (Exception e) {
                throw new IllegalStateException("The JWT public key file could not be read.", e);
            }
        } else {
            decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwksUri).build();
        }
        decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(
                JwtValidators.createDefaultWithIssuer(issuer), new JwtAudienceValidator(audience)));
        return decoder;
    }

    @Bean
    GatewayAuthFilter gatewayAuthFilter(ReactiveJwtDecoder decoder) {
        return new GatewayAuthFilter(decoder);
    }

    @Bean
    GatewayCorrelationFilter gatewayCorrelationFilter() {
        return new GatewayCorrelationFilter();
    }

    @Bean
    GatewayRateLimitFilter gatewayRateLimitFilter(ObjectProvider<ReactiveStringRedisTemplate> redis) {
        return new GatewayRateLimitFilter(redis.getIfAvailable());
    }
}
