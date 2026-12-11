package com.jobpulse.jobs;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jobpulse.common.JwtOwnerResolver;
import java.time.Instant;
import java.util.List;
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

/** B1 slice: job-aggregator validates JWT itself; state-changing calls need X-Requested-By. */
@WebMvcTest(SearchController.class)
@Import({SecurityConfig.class, JwtOwnerResolver.class})
class SearchSecurityTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        TestTokens.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @MockBean
    private SearchService service;

    private final UUID owner = UUID.randomUUID();
    private final UUID searchId = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();

    private String body() {
        return "{\"profileId\":\"" + profileId + "\",\"maxAgeDays\":7,\"country\":\"IN\","
                + "\"state\":\"Maharashtra\",\"locations\":[\"Pune\"],\"scope\":\"city\","
                + "\"remoteOk\":true,\"includeGlobalRemote\":false,\"includeSeniorRoles\":false,\"refresh\":false}";
    }

    @Test
    void noTokenIs401() throws Exception {
        mvc.perform(post("/api/searches").contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validBearerCreatesSearch() throws Exception {
        when(service.create(any())).thenReturn(new SearchState(searchId, owner, profileId, SearchState.RUNNING,
                Instant.now(), 0, "IN", "Maharashtra", List.of("Pune"), "city", 7, true, false, false, false,
                "Java", List.of()));
        mvc.perform(post("/api/searches")
                        .header("Authorization", "Bearer " + TestTokens.token(owner))
                        .header("X-Requested-By", "job-finder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.searchId").value(searchId.toString()));
    }

    /** Cross-user access to every {id} endpoint is 404 (ownership itself is
     *  enforced in SearchService.owned and covered by SearchServiceTest). */
    @Test
    void otherUsersSearchIs404OnResultsStreamAndDeeplinks() throws Exception {
        UUID other = UUID.randomUUID();
        when(service.results(searchId)).thenThrow(new SearchNotFoundException(searchId));
        when(service.stream(searchId)).thenThrow(new SearchNotFoundException(searchId));
        when(service.deeplinks(searchId)).thenThrow(new SearchNotFoundException(searchId));
        String bearer = "Bearer " + TestTokens.token(other);

        mvc.perform(get("/api/searches/{id}/results", searchId).header("Authorization", bearer))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/searches/{id}/stream", searchId).header("Authorization", bearer))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/searches/{id}/deeplinks", searchId).header("Authorization", bearer))
                .andExpect(status().isNotFound());
    }

    @Test
    void stateChangingWithoutRequestedByIs403() throws Exception {
        mvc.perform(post("/api/searches")
                        .header("Authorization", "Bearer " + TestTokens.token(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isForbidden());
    }
}
