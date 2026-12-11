package com.jobpulse.notify;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jobpulse.common.JwtOwnerResolver;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.SkillDto;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** B1 slice: notification-service validates JWT itself; unsubscribe stays a public token capability. */
@WebMvcTest({SavedSearchController.class, UnsubscribeController.class})
@Import({SecurityConfig.class, JwtOwnerResolver.class, SavedSearchService.class, UnsubscribeTokenService.class})
class SavedSearchSecurityTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        TestTokens.register(registry);
    }

    @TestConfiguration
    static class Beans {
        @Bean
        NotifyProperties notifyProperties() {
            return new NotifyProperties("http://localhost:5173", "digest@localhost", 50, "test-secret");
        }

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UnsubscribeTokenService tokens;

    @MockBean
    private SavedSearchRepository searches;

    @MockBean
    private DigestLogRepository logs;

    @MockBean
    private ProfileClient profiles;

    @MockBean
    private UserClient users;

    private final UUID owner = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();

    private String body() {
        return "{\"name\":\"Java jobs\",\"profileId\":\"" + profileId + "\",\"maxAgeDays\":7,"
                + "\"country\":\"IN\",\"state\":\"Maharashtra\",\"locations\":[\"Pune\"],\"scope\":\"city\","
                + "\"remoteOk\":true,\"includeGlobalRemote\":false,\"includeSeniorRoles\":false,\"digestEnabled\":true}";
    }

    @Test
    void savedSearchesNeedToken() throws Exception {
        mvc.perform(get("/api/saved-searches")).andExpect(status().isUnauthorized());
    }

    @Test
    void listWithTokenIsOk() throws Exception {
        when(searches.findByOwnerIdOrderByCreatedAtAsc(owner)).thenReturn(List.of());
        mvc.perform(get("/api/saved-searches").header("Authorization", "Bearer " + TestTokens.token(owner)))
                .andExpect(status().isOk());
    }

    @Test
    void createWithTokenAndGuardHeaderIs201() throws Exception {
        when(searches.countByOwnerId(owner)).thenReturn(0L);
        when(profiles.fetch(profileId)).thenReturn(new ProfileDto("Test User", 24, false,
                List.of("Java Developer"), List.of(new SkillDto("Java", "language", "advanced", "x")),
                "IN", "Maharashtra", List.of("Pune"), List.of()));
        when(users.emailOf(owner)).thenReturn("me@example.com");
        when(searches.save(any())).thenAnswer(inv -> {
            SavedSearch s = inv.getArgument(0);
            return s;
        });
        mvc.perform(post("/api/saved-searches")
                        .header("Authorization", "Bearer " + TestTokens.token(owner))
                        .header("X-Requested-By", "job-finder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isCreated());
    }

    /** Cross-user PATCH/DELETE on /api/saved-searches/{id} is 404 and must not
     *  change or delete the owner's saved search (criterion 18). */
    @Test
    void otherUsersSavedSearchIs404OnPatchAndDelete() throws Exception {
        UUID id = UUID.randomUUID();
        SavedSearch saved = new SavedSearch(id, owner, "me@example.com", "Java jobs", "{}", "{}", true);
        when(searches.findById(id)).thenReturn(Optional.of(saved));
        UUID other = UUID.randomUUID();
        String bearer = "Bearer " + TestTokens.token(other);

        mvc.perform(patch("/api/saved-searches/{id}", id)
                        .header("Authorization", bearer)
                        .header("X-Requested-By", "job-finder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hijacked\"}"))
                .andExpect(status().isNotFound());
        assertTrue(saved.getName().equals("Java jobs"));

        mvc.perform(delete("/api/saved-searches/{id}", id)
                        .header("Authorization", bearer)
                        .header("X-Requested-By", "job-finder"))
                .andExpect(status().isNotFound());
        verify(searches, never()).delete(any());
    }

    @Test
    void unsubscribeGetConfirmsOnlyPostDisables() throws Exception {
        UUID id = UUID.randomUUID();
        SavedSearch saved = new SavedSearch(id, owner, "me@example.com", "Java jobs", "{}", "{}", true);
        when(searches.findById(id)).thenReturn(Optional.of(saved));
        when(searches.save(any())).thenAnswer(inv -> inv.getArgument(0));
        String token = tokens.createToken(id);

        mvc.perform(get("/api/unsubscribe").param("token", token))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("stop daily digest")));
        assertTrue(saved.isDigestEnabled());

        mvc.perform(post("/api/unsubscribe").param("token", token))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("unsubscribed")));
        assertFalse(saved.isDigestEnabled());
    }
}
