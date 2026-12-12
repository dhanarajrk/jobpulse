package com.jobpulse.jobs;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Browser tailor endpoints (spec 14): POST trigger with regenerate flag, PUT edits, 404 problem responses. */
class TailorControllerTest {

    @Test
    void postAndPutShapesAndNotFound() throws Exception {
        TailorService service = mock(TailorService.class);
        var response = TailorServiceTest.response(UUID.randomUUID());
        UUID searchId = UUID.randomUUID();
        org.mockito.Mockito.doThrow(new TailorNotFoundException("Job not found: x")).when(service)
                .tailor(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.anyBoolean());
        org.mockito.Mockito.doReturn(response).when(service).tailor(searchId, "job-1", true);
        UUID tailorId = UUID.fromString(response.tailorId());
        when(service.edit(ArgumentMatchers.eq(tailorId), ArgumentMatchers.any())).thenReturn(response);

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new TailorController(service)).build();
        mvc.perform(post("/api/searches/{id}/jobs/{jobId}/tailor?regenerate=true", searchId, "job-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("deterministic_fallback"))
                .andExpect(jsonPath("$.resume.experience[0].title").value("Software Engineer"));
        verify(service).tailor(searchId, "job-1", true);

        mvc.perform(put("/api/tailored/{id}", tailorId).contentType(MediaType.APPLICATION_JSON)
                .content(new JsonMapper().writeValueAsString(response)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tailorId").value(response.tailorId()));

        mvc.perform(post("/api/searches/{id}/jobs/{jobId}/tailor", searchId, "missing"))
                .andExpect(status().isNotFound());
    }
}
