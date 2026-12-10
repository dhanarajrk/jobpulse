package com.jobpulse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.resume.CandidateProfile;
import com.jobpulse.resume.CandidateProfileRepository;
import com.jobpulse.resume.Locations;
import com.jobpulse.resume.ProfileController;
import com.jobpulse.resume.ProfileService;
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
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** End-to-end security slice: JWT entry point, request guard, ownership, refresh rotation. */
@WebMvcTest(controllers = {AuthController.class, MeController.class, ProfileController.class})
@Import({SecurityConfig.class, TokenService.class, AppUserService.class,
        GoogleLoginSuccessHandler.class, AccountService.class, JwtOwnerResolver.class,
        ProfileService.class, SecurityApiTest.TestBeans.class})
class SecurityApiTest {

    private static final String APP = "http://localhost:5173";

    @TestConfiguration
    static class TestBeans {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        SkillCatalog skillCatalog(ObjectMapper mapper) {
            return new SkillCatalog(mapper);
        }

        @Bean
        Locations locations(ObjectMapper mapper) {
            return new Locations(mapper);
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private AppUserRepository users;
    @MockBean
    private RefreshTokenRepository refreshTokens;
    @MockBean
    private CandidateProfileRepository profiles;

    private final AppUser userA = new AppUser(UUID.randomUUID(), "sub-a", "a@example.com", "A");
    private final AppUser userB = new AppUser(UUID.randomUUID(), "sub-b", "b@example.com", "B");
    private final Map<String, RefreshToken> byHash = new LinkedHashMap<>();
    private final UUID profileId = UUID.randomUUID();

    @BeforeEach
    void setUp() throws Exception {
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
        String json = objectMapper.writeValueAsString(profileJson());
        when(profiles.findById(profileId))
                .thenReturn(Optional.of(new CandidateProfile(profileId, userA.getId(), json)));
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
    void otherUsersProfileIs404OnGetAndPut() throws Exception {
        String bearerB = "Bearer " + tokenService.issueAccessToken(userB);
        mockMvc.perform(get("/api/profiles/{id}", profileId).header("Authorization", bearerB))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/profiles/{id}", profileId)
                        .header("Authorization", bearerB)
                        .header("X-Requested-By", "job-finder")
                        .header("Origin", APP)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(profileJson())))
                .andExpect(status().isNotFound());
    }

    @Test
    void stateChangingRequestWithoutHeaderGets403() throws Exception {
        mockMvc.perform(post("/api/auth/logout")).andExpect(status().isForbidden());
        String bearer = "Bearer " + tokenService.issueAccessToken(userA);
        mockMvc.perform(put("/api/profiles/{id}", profileId)
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(profileJson())))
                .andExpect(status().isForbidden());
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
                        org.hamcrest.Matchers.containsString("code_challenge_method=S256"))));
    }

    @Test
    void devLoginDoesNotExistInProdProfile() throws Exception {
        mockMvc.perform(get("/dev/login").header("Authorization",
                        "Bearer " + tokenService.issueAccessToken(userA)))
                .andExpect(status().isNotFound());
    }

    private static com.jobpulse.resume.Profile profileJson() {
        return new com.jobpulse.resume.Profile("Priya Sharma", null, null, 0, true,
                List.of(), List.of(), List.of(), List.of(), List.of(),
                "IN", "Kerala", List.of(), List.of());
    }
}
