package com.jobpulse.jobs;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.ScoredJobDto;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** B2: matching-service down (500s) still yields newest-first unscored jobs flagged "ranking unavailable". */
class ScoringClientTest {

    private WireMockServer server;
    private ScoringClient client;
    private final ProfileDto profile = new ProfileDto("Test", 12, false, List.of("Java Developer"),
            List.of(), "IN", "Maharashtra", List.of("Pune"), List.of());

    @BeforeEach
    void start() {
        server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.start();
        client = new ScoringClient(RestClient.builder(), server.baseUrl(), "key");
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private static Job job(String id, Instant postedAt) {
        return new Job(id, "test", "Java Developer", "Acme", "Pune", "IN", "Maharashtra", "Pune",
                false, "full-time", null, "desc", "https://example.com", postedAt,
                Instant.parse("2026-01-04T00:00:00Z"), List.of("Java"));
    }

    @Test
    void scoredResponseIsReturned() throws Exception {
        ScoredJobDto scored = new ScoredJobDto("1", "test", "Java Developer", "Acme", "Pune", "IN",
                "Maharashtra", "Pune", false, "full-time", null, "desc", "https://example.com",
                Instant.parse("2026-01-03T00:00:00Z"), Instant.parse("2026-01-04T00:00:00Z"),
                List.of("Java"), 82.0, List.of("Java"), List.of(), List.of("matches"));
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        server.stubFor(post(urlPathEqualTo("/internal/score")).willReturn(okJson(mapper.writeValueAsString(List.of(scored)))));

        List<ScoredJobDto> result = client.rank(UUID.randomUUID(), profile,
                List.of(job("1", Instant.parse("2026-01-03T00:00:00Z"))), Instant.parse("2026-01-04T00:00:00Z"));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).score()).isEqualTo(82.0);
    }

    @Test
    void matchingDownFallsBackToUnscoredNewestFirst() {
        server.stubFor(post(urlPathEqualTo("/internal/score")).willReturn(serverError()));
        List<Job> jobs = List.of(
                job("old", Instant.parse("2026-01-01T00:00:00Z")),
                job("undated", null),
                job("new", Instant.parse("2026-01-03T00:00:00Z")));

        List<ScoredJobDto> result = client.rank(UUID.randomUUID(), profile, jobs,
                Instant.parse("2026-01-04T00:00:00Z"));

        server.verify(3, postRequestedFor(urlPathEqualTo("/internal/score"))); // initial + 2 retries
        assertThat(result).extracting(ScoredJobDto::id).containsExactly("new", "old", "undated");
        assertThat(result).allSatisfy(scored -> {
            assertThat(scored.score()).isZero();
            assertThat(scored.reasons()).contains("ranking unavailable");
        });
    }
}
