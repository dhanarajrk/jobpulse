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

class GreenhouseSourceTest {

    private static final SearchRequest REQUEST =
            new SearchRequest(null, null, null, null, 0, false, false, null, null, 0, false);

    private static final String FIXTURE = """
            {"jobs":[{"id":12345,"title":"Software Engineer","company_name":"Airbnb",
            "location":{"name":"Bangalore, India"},
            "absolute_url":"https://boards.greenhouse.io/airbnb/jobs/12345",
            "first_published":"2026-12-10T08:00:00Z","updated_at":"2026-12-10T09:00:00Z",
            "content":"&amp;lt;p&amp;gt;Java developer with Spring Boot.&amp;lt;/p&amp;gt;"}],
            "meta":{"total":1}}
            """;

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
    void mapsBoardResponseToRawJobs() {
        server.stubFor(get(urlPathEqualTo("/v1/boards/airbnb/jobs"))
                .withQueryParam("content", equalTo("true"))
                .willReturn(okJson(FIXTURE)));
        GreenhouseSource source = new GreenhouseSource(new Resilience(),
                new Companies(Map.of("greenhouse", List.of("airbnb"))), server.baseUrl());

        List<RawJob> jobs = source.fetch(REQUEST);

        assertThat(jobs).hasSize(1);
        RawJob job = jobs.get(0);
        assertThat(job.source()).isEqualTo("greenhouse");
        assertThat(job.sourceJobId()).isEqualTo("12345");
        assertThat(job.title()).isEqualTo("Software Engineer");
        assertThat(job.company()).isEqualTo("Airbnb");
        assertThat(job.location()).isEqualTo("Bangalore, India");
        assertThat(job.applyUrl()).isEqualTo("https://boards.greenhouse.io/airbnb/jobs/12345");
        assertThat(job.postedAt()).isEqualTo(Instant.parse("2026-12-10T08:00:00Z"));
        assertThat(HtmlToText.toPlainText(job.description())).isEqualTo("Java developer with Spring Boot.");
    }
}
