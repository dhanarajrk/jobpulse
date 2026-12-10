package com.jobpulse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;

class TokenServiceTest {

    private final Map<String, RefreshToken> byHash = new LinkedHashMap<>();
    private final AppUser user = new AppUser(UUID.randomUUID(), "google-sub-1", "a@example.com", "A");
    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        RefreshTokenRepository refreshTokens = mock(RefreshTokenRepository.class);
        when(refreshTokens.save(any(RefreshToken.class))).thenAnswer(inv -> {
            RefreshToken token = inv.getArgument(0);
            byHash.put(token.getTokenHash(), token);
            return token;
        });
        when(refreshTokens.findByTokenHash(any(String.class)))
                .thenAnswer(inv -> Optional.ofNullable(byHash.get(inv.getArgument(0))));
        when(refreshTokens.findByFamilyId(any(UUID.class))).thenAnswer(inv -> byHash.values().stream()
                .filter(t -> t.getFamilyId().equals(inv.getArgument(0))).toList());
        AppUserRepository users = mock(AppUserRepository.class);
        when(users.findById(user.getId())).thenReturn(Optional.of(user));

        tokenService = new TokenService(
                new AuthProperties("jobpulse", "job-finder", "http://localhost:5173", "", "", "", "id", "secret"),
                refreshTokens, users);
    }

    @Test
    void accessTokenCarriesTheExpectedClaims() {
        var jwt = tokenService.decodeAccessToken(tokenService.issueAccessToken(user));
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("jobpulse");
        assertThat(jwt.getAudience()).containsExactly("job-finder");
        assertThat(jwt.getSubject()).isEqualTo(user.getId().toString());
        assertThat(jwt.getClaimAsString("email")).isEqualTo("a@example.com");
        assertThat(jwt.getId()).isNotBlank();
        assertThat(jwt.getExpiresAt()).isAfter(Instant.now().plusSeconds(840));
        assertThat(jwt.getExpiresAt()).isBefore(Instant.now().plusSeconds(960));
    }

    @Test
    void expiredTokenIsRejected() {
        String token = tokenService.encodeAccessToken(user.getId(), user.getEmail(), "job-finder",
                Instant.now().minusSeconds(300), Instant.now().minusSeconds(120));
        assertThatThrownBy(() -> tokenService.decodeAccessToken(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void wrongAudienceTokenIsRejected() {
        String token = tokenService.encodeAccessToken(user.getId(), user.getEmail(), "someone-else",
                Instant.now().plusSeconds(300));
        assertThatThrownBy(() -> tokenService.decodeAccessToken(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void refreshTokensAreStoredOnlyAsHashes() {
        var issued = tokenService.startFamily(user);
        assertThat(byHash.keySet()).contains(TokenService.hash(issued.refreshToken()));
        assertThat(byHash.keySet()).doesNotContain(issued.refreshToken());
    }

    @Test
    void rotationRevokesThePresentedToken() {
        var first = tokenService.startFamily(user);
        var second = tokenService.rotate(first.refreshToken());
        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
        assertThat(byHash.get(TokenService.hash(first.refreshToken())).isRevoked()).isTrue();
        assertThat(byHash.get(TokenService.hash(second.refreshToken())).isRevoked()).isFalse();
    }

    @Test
    void reusingARotatedTokenRevokesTheWholeFamily() {
        var first = tokenService.startFamily(user);
        var second = tokenService.rotate(first.refreshToken());
        assertThatThrownBy(() -> tokenService.rotate(first.refreshToken()))
                .isInstanceOf(InvalidTokenException.class);
        assertThat(byHash.get(TokenService.hash(second.refreshToken())).isRevoked()).isTrue();
    }

    @Test
    void unknownRefreshTokenIsRejected() {
        assertThatThrownBy(() -> tokenService.rotate("no-such-token"))
                .isInstanceOf(InvalidTokenException.class);
        assertThatThrownBy(() -> tokenService.rotate(null)).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void logoutRevokesTheFamily() {
        var issued = tokenService.startFamily(user);
        tokenService.logout(issued.refreshToken());
        assertThat(byHash.values()).allMatch(RefreshToken::isRevoked);
        tokenService.logout(null); // absent token: no error
    }
}
