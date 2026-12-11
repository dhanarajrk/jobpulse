package com.jobpulse.matching;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** B4: health groups and prometheus are exposed for probes/scraping, everything else stays closed. */
@SpringBootTest
@AutoConfigureMockMvc
// Opt out of the test-context observability disabling so real prometheus export is active.
@AutoConfigureObservability
class ActuatorExposureTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void healthGroupsAreUp() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    }

    @Test
    void prometheusIsExposedForInternalScraping() throws Exception {
        mvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("jvm_memory_used_bytes")));
    }

    @Test
    void envEndpointStaysClosed() throws Exception {
        // Not exposed: the security chain rejects unauthenticated calls before routing.
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }
}
