package com.jobpulse.resume;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.JwtOwnerResolver;
import com.jobpulse.common.Locations;
import com.jobpulse.common.skills.SkillCatalog;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** B1 slice: resume-service validates JWT itself and keeps the owner check (404 for others). */
@WebMvcTest(ProfileController.class)
@Import({SecurityConfig.class, JwtOwnerResolver.class, ProfileService.class, SkillCatalog.class, Locations.class})
class ProfileSecurityTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        TestTokens.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @MockBean
    private CandidateProfileRepository repository;

    private final UUID owner = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();

    private String profileJson() throws Exception {
        Profile profile = new Profile("Test User",
                new Contact("me@example.com", "+91-9999999999", "Pune", List.of()),
                "Java dev", 24, false, List.of("Java Developer"),
                List.of(new Skill("Java", "language", "advanced", "x")),
                List.of(), List.of(), List.of(), "IN", "Maharashtra", List.of("Pune"), List.of());
        return mapper.writeValueAsString(profile);
    }

    private void stubProfileOf(UUID profileOwner) throws Exception {
        when(repository.findById(profileId))
                .thenReturn(Optional.of(new CandidateProfile(profileId, profileOwner, profileJson())));
    }

    @Test
    void noTokenIs401() throws Exception {
        mvc.perform(get("/api/profiles/{id}", profileId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ownProfileIsReadableByBearerToken() throws Exception {
        stubProfileOf(owner);
        mvc.perform(get("/api/profiles/{id}", profileId)
                        .header("Authorization", "Bearer " + TestTokens.token(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Test User"));
    }

    @Test
    void otherUsersProfileIs404OnGetAndPut() throws Exception {
        stubProfileOf(UUID.randomUUID());
        String token = TestTokens.token(owner);
        mvc.perform(get("/api/profiles/{id}", profileId).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/profiles/{id}", profileId)
                        .header("Authorization", "Bearer " + token)
                        .header("X-Requested-By", "job-finder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(profileJson()))
                .andExpect(status().isNotFound());
    }

    @Test
    void stateChangingPutWithoutRequestedByIs403() throws Exception {
        stubProfileOf(owner);
        mvc.perform(put("/api/profiles/{id}", profileId)
                        .header("Authorization", "Bearer " + TestTokens.token(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(profileJson()))
                .andExpect(status().isForbidden());
    }
}
