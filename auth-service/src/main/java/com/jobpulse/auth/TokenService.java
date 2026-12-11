package com.jobpulse.auth;

import com.jobpulse.common.RsaKeys;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Access tokens: RS256 JWTs, 15 minutes, claims iss/aud/sub/email/iat/exp/jti, header kid.
 * Refresh tokens: opaque, 14 days, stored only as SHA-256 hashes, rotated on every use.
 * Reusing an already-rotated refresh token revokes its whole family.
 */
@Service
public class TokenService {

    public static final String ACCESS_COOKIE = "access_token";
    public static final String REFRESH_COOKIE = "refresh_token";
    static final String KEY_ID = "jobpulse-1";
    static final Duration ACCESS_TTL = Duration.ofMinutes(15);
    static final Duration REFRESH_TTL = Duration.ofDays(14);

    public record IssuedTokens(String accessToken, String refreshToken) {
    }

    private final AuthProperties properties;
    private final RefreshTokenRepository refreshTokens;
    private final AppUserRepository users;
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final java.security.interfaces.RSAPublicKey publicKey;

    public TokenService(AuthProperties properties, RefreshTokenRepository refreshTokens,
            AppUserRepository users) {
        this.properties = properties;
        this.refreshTokens = refreshTokens;
        this.users = users;
        RsaKeys keys = RsaKeys.loadOrGenerate(properties.privateKeyPath(), properties.publicKeyPath());
        this.publicKey = keys.publicKey();
        RSAKey signingKey = new RSAKey.Builder(keys.publicKey())
                .privateKey(keys.privateKey())
                .keyID(KEY_ID)
                .build();
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(signingKey)));
        NimbusJwtDecoder jwtDecoder = NimbusJwtDecoder.withPublicKey(keys.publicKey()).build();
        jwtDecoder.setJwtValidator(JwtValidators.createDefaultWithValidators(
                JwtValidators.createDefaultWithIssuer(properties.issuer()),
                new JwtAudienceValidator(properties.audience())));
        this.decoder = jwtDecoder;
    }

    public String issueAccessToken(AppUser user) {
        return encodeAccessToken(user.getId(), user.getEmail(), properties.audience(),
                Instant.now().plus(ACCESS_TTL));
    }

    /** Package-private so tests can mint expired or wrong-audience tokens. */
    String encodeAccessToken(UUID userId, String email, String audience, Instant expiresAt) {
        return encodeAccessToken(userId, email, audience, Instant.now(), expiresAt);
    }

    String encodeAccessToken(UUID userId, String email, String audience, Instant issuedAt, Instant expiresAt) {
        Instant now = issuedAt;
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(KEY_ID).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(userId.toString())
                .audience(java.util.List.of(audience))
                .claim("email", email)
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString())
                .build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /** Public half of the signing key as a JWKS document, for the other services (spec 20.3). Never contains private material. */
    public String jwksJson() {
        try {
            RSAKey key = new RSAKey.Builder(publicKey).keyID(KEY_ID).build();
            return com.nimbusds.jose.util.JSONObjectUtils.toJSONString(new JWKSet(key).toJSONObject());
        } catch (Exception e) {
            throw new IllegalStateException("The JWKS document could not be built.", e);
        }
    }

    /** Throws JwtException (or a subclass) when the signature, issuer, audience or expiry is wrong. */
    public Jwt decodeAccessToken(String token) {
        return decoder.decode(token);
    }

    /** Starts a new refresh-token family (called at login) and returns both tokens. */
    @Transactional
    public IssuedTokens startFamily(AppUser user) {
        String refreshToken = createRefreshToken(user.getId(), UUID.randomUUID());
        return new IssuedTokens(issueAccessToken(user), refreshToken);
    }

    /**
     * Rotates a refresh token: the presented token is revoked and a fresh pair in the same
     * family is issued. Presenting an already-revoked token revokes the whole family.
     */
    @Transactional
    public IssuedTokens rotate(String rawRefreshToken) {
        RefreshToken presented = findByHash(rawRefreshToken);
        if (presented.isRevoked()) {
            revokeFamily(presented.getFamilyId());
            throw new InvalidTokenException("This refresh token was already used.");
        }
        if (presented.isExpired(Instant.now())) {
            throw new InvalidTokenException("The refresh token has expired.");
        }
        presented.revoke(Instant.now());
        refreshTokens.save(presented);
        AppUser user = users.findById(presented.getUserId())
                .orElseThrow(() -> new InvalidTokenException("The token owner no longer exists."));
        String refreshToken = createRefreshToken(user.getId(), presented.getFamilyId());
        return new IssuedTokens(issueAccessToken(user), refreshToken);
    }

    /** Logout: revokes the presented token's family. Absent or unknown tokens are ignored. */
    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokens.findByTokenHash(hash(rawRefreshToken))
                .ifPresent(token -> revokeFamily(token.getFamilyId()));
    }

    private String createRefreshToken(UUID userId, UUID familyId) {
        String raw = newRefreshValue();
        refreshTokens.save(new RefreshToken(UUID.randomUUID(), userId, familyId, hash(raw),
                Instant.now().plus(REFRESH_TTL)));
        return raw;
    }

    private RefreshToken findByHash(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new InvalidTokenException("No refresh token was presented.");
        }
        return refreshTokens.findByTokenHash(hash(rawRefreshToken))
                .orElseThrow(() -> new InvalidTokenException("The refresh token is not recognised."));
    }

    private void revokeFamily(UUID familyId) {
        Instant now = Instant.now();
        for (RefreshToken token : refreshTokens.findByFamilyId(familyId)) {
            if (!token.isRevoked()) {
                token.revoke(now);
                refreshTokens.save(token);
            }
        }
    }

    public void setTokenCookies(HttpServletResponse response, IssuedTokens tokens) {
        setAccessCookie(response, tokens.accessToken());
        setRefreshCookie(response, tokens.refreshToken());
    }

    public void setAccessCookie(HttpServletResponse response, String token) {
        addCookie(response, ResponseCookie.from(ACCESS_COOKIE, token)
                .httpOnly(true).secure(true).sameSite("Lax").path("/api").maxAge(ACCESS_TTL));
    }

    public void setRefreshCookie(HttpServletResponse response, String token) {
        addCookie(response, ResponseCookie.from(REFRESH_COOKIE, token)
                .httpOnly(true).secure(true).sameSite("Strict").path("/api/auth").maxAge(REFRESH_TTL));
    }

    public void clearTokenCookies(HttpServletResponse response) {
        addCookie(response, ResponseCookie.from(ACCESS_COOKIE, "")
                .httpOnly(true).secure(true).sameSite("Lax").path("/api").maxAge(Duration.ZERO));
        addCookie(response, ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true).secure(true).sameSite("Strict").path("/api/auth").maxAge(Duration.ZERO));
    }

    private void addCookie(HttpServletResponse response, ResponseCookie.ResponseCookieBuilder cookie) {
        if (properties.cookieDomain() != null && !properties.cookieDomain().isBlank()) {
            cookie.domain(properties.cookieDomain());
        }
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.build().toString());
    }

    public static String cookieValue(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    static String hash(String rawValue) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawValue.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
    }

    private static String newRefreshValue() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
