package com.jobpulse.matching;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** B2 contract: /internal/score needs the internal key (spec 05/20.4); no key or wrong key is 401. */
@WebMvcTest(ScoringController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jobpulse.internal-key=test-key")
class InternalScoringContractTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private Scorer scorer;

    @Test
    void missingKeyIs401() throws Exception {
        mvc.perform(post("/internal/score").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongKeyIs401() throws Exception {
        mvc.perform(post("/internal/score").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .header("X-Internal-Key", "wrong")
                        .header("X-On-Behalf-Of", UUID.randomUUID().toString()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void correctKeyIs200() throws Exception {
        when(scorer.rank(any(), any(), any())).thenReturn(List.of());
        mvc.perform(post("/internal/score").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .header("X-Internal-Key", "test-key")
                        .header("X-On-Behalf-Of", UUID.randomUUID().toString()))
                .andExpect(status().isOk());
    }
}
