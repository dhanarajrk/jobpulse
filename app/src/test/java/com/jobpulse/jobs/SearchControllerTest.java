package com.jobpulse.jobs;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class SearchControllerTest {

    private final SearchService service = mock(SearchService.class);
    private final UUID searchId = UUID.randomUUID();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new SearchController(service)).build();
    }

    @Test
    void createReturnsSearchId() throws Exception {
        when(service.create(any())).thenReturn(state());

        mockMvc.perform(post("/api/searches").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.searchId").value(searchId.toString()));
    }

    @Test
    void invalidFreshnessIs400() throws Exception {
        when(service.create(any())).thenThrow(new SearchValidationException("maxAgeDays must be one of 1, 3, 7 or 14."));

        mockMvc.perform(post("/api/searches").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxAgeDays\":5}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownSearchIs404() throws Exception {
        when(service.results(searchId)).thenThrow(new SearchNotFoundException(searchId));

        mockMvc.perform(get("/api/searches/{id}/results", searchId))
                .andExpect(status().isNotFound());
    }

    @Test
    void resultsReturnsJobsSoFar() throws Exception {
        when(service.results(searchId)).thenReturn(SearchResults.from(state()));

        mockMvc.perform(get("/api/searches/{id}/results", searchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.jobs").isArray());
    }

    private SearchState state() {
        return new SearchState(searchId, UUID.randomUUID(), UUID.randomUUID(), SearchState.RUNNING,
                Instant.now(), 0, "IN", "Maharashtra", List.of("Pune"), "country", 7, false, false,
                false, false, "Python Developer Python", List.of());
    }
}
