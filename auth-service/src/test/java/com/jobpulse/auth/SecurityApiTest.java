package com.jobpulse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jobpulse.common.JwtOwnerResolver;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

/** Auth-service security slice: JWT entry point, request guard, refresh rotation, Google PKCE. */
@WebMvcTest(controllers = {AuthController.class, MeController.class, JwksController.class})
@Import({SecurityConfig.class, TokenService.class, AppUserService.class,
        GoogleLoginSuccessHandler.class, AccountService.class, JwtOwnerResolver.class})
class SecurityApiTest {

    private static final String APP = "http://localhost:5173";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;

    @MockBean
    private AppUserRepository users;
    @MockBean
    private RefreshTokenRepository refreshTokens;
    @MockBean
    private OutboxEventRepository outbox;

    private final AppUser userA = new AppUser(UUID.randomUUID(), "sub-a", "a@example.com", "A");
    private final AppUser userB = new AppUser(UUID.randomUUID(), "sub-b", "b@example.com", "B");
    private final Map<String, RefreshToken> byHash = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        byHash.clear();
        when(users.findById(userA.getId())).thenReturn(Optional.of(userA));
        when(users.findById(userB.getId())).thenReturn(Optional.of(userB));
        when(refreshTokens.save(any(RefreshToken.class))).thenAnswer(inv -> {
            RefreshToken token = inv.getArgument(0);
            byHash.put(token.getTokenHash(), token);
            return token;
        });
        when(refreshTokens.findByTokenHash(any(String.class)))
                .thenAnswer(inv -> Optional.ofNullable(byHash.get(inv.getArgument(0))));
        when(refreshTokens.findByFamilyId(any(UUID.class))).thenAnswer(inv -> byHash.values().stream()
                .filter(t -> t.getFamilyId().equals(inv.getArgument(0))).toList());
    }

    @Test
    void noTokenGets401() throws Exception {
        mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenGets401() throws Exception {
        String token = tokenService.encodeAccessToken(userA.getId(), userA.getEmail(), "job-finder",
                Instant.now().minusSeconds(300), Instant.now().minusSeconds(120));
        mockMvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongAudienceTokenGets401() throws Exception {
        String token = tokenService.encodeAccessToken(userA.getId(), userA.getEmail(), "wrong",
                Instant.now().plusSeconds(300));
        mockMvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validBearerAndCookieTokensReachMe() throws Exception {
        mockMvc.perform(get("/api/me").header("Authorization", "Bearer " + tokenService.issueAccessToken(userA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("a@example.com"));
        mockMvc.perform(get("/api/me").cookie(new Cookie("access_token", tokenService.issueAccessToken(userA))))
                .andExpect(status().isOk());
    }

    @Test
    void jwtReplacesRestoredOAuthSessionAuthentication() throws Exception {
        // After a real Google login the session holds an authentication named by the Google
        // subject; a valid JWT cookie must replace it (OwnerResolver expects our user id).
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("110211506799118677941", null, List.of()));
        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie(TokenService.ACCESS_COOKIE, tokenService.issueAccessToken(userA)));
        try {
            new JwtAuthenticationFilter(tokenService).doFilter(request, new MockHttpServletResponse(),
                    (req, res) -> { });
            assertThat(SecurityContextHolder.getContext().getAuthentication().getName())
                    .isEqualTo(userA.getId().toString());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void stateChangingRequestWithoutHeaderGets403() throws Exception {
        mockMvc.perform(post("/api/auth/logout")).andExpect(status().isForbidden());
    }

    @Test
    void stateChangingRequestWithBadOriginGets403() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .header("X-Requested-By", "job-finder")
                        .header("Origin", "https://evil.example.com"))
                .andExpect(status().isForbidden());
    }

    @Test
    void logoutWithGuardsClearsCookies() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .header("X-Requested-By", "job-finder")
                        .header("Origin", APP))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("access_token=")));
    }

    @Test
    void refreshRotatesAndReuseRevokesFamily() throws Exception {
        var issued = tokenService.startFamily(userA);
        mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-By", "job-finder")
                        .header("Origin", APP)
                        .cookie(new Cookie("refresh_token", issued.refreshToken())))
                .andExpect(status().isNoContent());
        assertThat(byHash.get(TokenService.hash(issued.refreshToken())).isRevoked()).isTrue();

        mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-By", "job-finder")
                        .header("Origin", APP)
                        .cookie(new Cookie("refresh_token", issued.refreshToken())))
                .andExpect(status().isUnauthorized());
        assertThat(byHash.values()).allMatch(RefreshToken::isRevoked);
    }

    @Test
    void refreshWithoutTokenGets401() throws Exception {
        mockMvc.perform(post("/api/auth/refresh")
                        .header("X-Requested-By", "job-finder")
                        .header("Origin", APP))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void googleLoginInitiationRedirectsWithPkce() throws Exception {
        mockMvc.perform(get("/api/auth/login/google"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("https://accounts.google.com/o/oauth2/v2/auth"),
                        org.hamcrest.Matchers.containsString("code_challenge="),
                        org.hamcrest.Matchers.containsString("code_challenge_method=S256"),
                        org.hamcrest.Matchers.containsString("redirect_uri=" + APP + SecurityConfig.CALLBACK_PATH))));
    }

    @Test
    void devLoginDoesNotExistInProdProfile() throws Exception {
        mockMvc.perform(get("/dev/login").header("Authorization",
                        "Bearer " + tokenService.issueAccessToken(userA)))
                .andExpect(status().isNotFound());
    }

    @Test
    void jwksEndpointPublishesPublicKeyOnly() throws Exception {
        mockMvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kid").value("jobpulse-1"))
                .andExpect(jsonPath("$.keys[0].d").doesNotExist());
        assertThat(tokenService.jwksJson()).contains("\"kty\":\"RSA\"");
    }
}
