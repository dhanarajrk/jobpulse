package com.jobpulse.jobs;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LeverSourceTest {

    private static final SearchRequest REQUEST =
            new SearchRequest(null, null, null, null, 0, false, false, null, null, 0, false);
    private static final Instant POSTED = Instant.parse("2026-12-10T08:00:00Z");

    private WireMockServer server;

    @BeforeEach
    void start() {
        server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @Test
    void mapsPostingArrayToRawJobs() {
        String fixture = """
                [{"id":"lever-1","text":"Software Engineer",
                "categories":{"location":"Bengaluru, India","commitment":"Full-time"},
                "workplaceType":"remote","createdAt":%d,
                "hostedUrl":"https://jobs.lever.co/spotify/lever-1",
                "applyUrl":"https://jobs.lever.co/spotify/lever-1/apply",
                "descriptionPlain":"Java Spring Boot Microservices","description":"<p>ignored</p>"}]
                """.formatted(POSTED.toEpochMilli());
        server.stubFor(get(urlPathEqualTo("/v0/postings/spotify"))
                .withQueryParam("mode", equalTo("json"))
                .willReturn(okJson(fixture)));
        LeverSource source = new LeverSource(new Resilience(),
                new Companies(Map.of("lever", List.of("spotify"))), server.baseUrl());

        List<RawJob> jobs = source.fetch(REQUEST);

        assertThat(jobs).hasSize(1);
        RawJob job = jobs.get(0);
        assertThat(job.source()).isEqualTo("lever");
        assertThat(job.sourceJobId()).isEqualTo("lever-1");
        assertThat(job.title()).isEqualTo("Software Engineer");
        assertThat(job.company()).isNull();
        assertThat(job.location()).isEqualTo("Bengaluru, India");
        assertThat(job.remote()).isTrue();
        assertThat(job.postedAt()).isEqualTo(POSTED);
        assertThat(job.applyUrl()).isEqualTo("https://jobs.lever.co/spotify/lever-1/apply");
        assertThat(job.employmentType()).isEqualTo("full-time");
        assertThat(job.description()).isEqualTo("Java Spring Boot Microservices");
    }
}
