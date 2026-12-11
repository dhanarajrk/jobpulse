package com.jobpulse.common;

import java.nio.file.Path;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Builds the resource-server JWT decoder every service uses (spec 20.4): JWKS from auth-service. */
public final class JwtDecoders {

    private JwtDecoders() {
    }

    public static JwtDecoder create(String jwksUri, String publicKeyPath, String issuer, String audience) {
        NimbusJwtDecoder decoder;
        if (publicKeyPath != null && !publicKeyPath.isBlank()) {
            // Tests mint tokens with their own key pair and point services at its public half.
            try {
                decoder = NimbusJwtDecoder.withPublicKey(RsaKeys.parsePublic(Path.of(publicKeyPath))).build();
            } catch (Exception e) {
                throw new IllegalStateException("The JWT public key file could not be read.", e);
            }
        } else {
            decoder = NimbusJwtDecoder.withJwkSetUri(jwksUri).build();
        }
        decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(
                JwtValidators.createDefaultWithIssuer(issuer), new JwtAudienceValidator(audience)));
        return decoder;
    }
}
