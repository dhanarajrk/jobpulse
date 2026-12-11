package com.jobpulse.matching;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.RankRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ScoringControllerTest {

    @Test
    void rankEndpointReturnsScoredDtos() throws Exception {
        Scorer scorer = mock(Scorer.class);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        JobDto job = new JobDto("job-1", "test", "Java Developer", "Acme", "Pune, India", "IN",
                "Maharashtra", "Pune", false, "full-time", null, "desc", "https://example.com", now, now,
                List.of("Java"));
        when(scorer.rank(any(), any(), any())).thenReturn(List.of(new ScoredJob(job, 82.0,
                new ScoreBreakdown(new ScoreComponents(10, 10, 10, 10, 10), List.of("Java"), List.of()),
                List.of("matches"))));

        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        ProfileDto profile = new ProfileDto("Test", 12, false, List.of("Java Developer"), List.of(),
                "IN", "Maharashtra", List.of("Pune"), List.of());
        String body = mapper.writeValueAsString(new RankRequest(profile, List.of(job), now));

        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ScoringController(scorer)).build();
        mvc.perform(post("/internal/scoring/rank").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Java Developer"))
                .andExpect(jsonPath("$[0].score").value(82.0));
        // B2: job-aggregator calls POST /internal/score.
        mvc.perform(post("/internal/score").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].score").value(82.0));
    }
}
