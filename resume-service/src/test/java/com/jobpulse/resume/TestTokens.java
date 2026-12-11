package com.jobpulse.resume;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;

/** Test-only RSA keypair: publishes the public PEM for the resource-server decoder and mints tokens. */
final class TestTokens {

    private static final KeyPair KEYS = generate();
    static final String PUBLIC_KEY_PATH = writePublic();

    private TestTokens() {
    }

    private static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String writePublic() {
        try {
            String b64 = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(KEYS.getPublic().getEncoded());
            var path = Files.createTempFile("test-public-key", ".pem");
            Files.writeString(path, "-----BEGIN PUBLIC KEY-----\n" + b64 + "\n-----END PUBLIC KEY-----\n");
            return path.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static void register(DynamicPropertyRegistry registry) {
        registry.add("jobpulse.auth.public-key-path", () -> PUBLIC_KEY_PATH);
    }

    static String token(UUID subject) {
        RSAKey jwk = new RSAKey.Builder((RSAPublicKey) KEYS.getPublic())
                .privateKey((RSAPrivateKey) KEYS.getPrivate()).keyID("test-kid").build();
        var encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("jobpulse").audience(java.util.List.of("job-finder")).subject(subject.toString())
                .issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId("test-kid").build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
