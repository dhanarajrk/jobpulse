package com.jobpulse.jobs;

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

class AshbySourceTest {

    private static final SearchRequest REQUEST =
            new SearchRequest(null, null, null, null, 0, false, false, null, null, 0, false);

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
    void mapsJobBoardToRawJobs() {
        String fixture = """
                {"jobs":[{"id":"abc-1","title":"Software Engineer","location":"Bengaluru, India",
                "isRemote":true,"workplaceType":"Remote","employmentType":"FullTime",
                "publishedAt":"2026-12-10T08:00:00Z",
                "jobUrl":"https://jobs.ashbyhq.com/linear/abc-1",
                "applyUrl":"https://jobs.ashbyhq.com/linear/abc-1/application",
                "descriptionPlain":"Java Spring Boot Microservices","descriptionHtml":"<p>ignored</p>"}]}
                """;
        server.stubFor(get(urlPathEqualTo("/posting-api/job-board/linear")).willReturn(okJson(fixture)));
        AshbySource source = new AshbySource(new Resilience(),
                new Companies(Map.of("ashby", List.of("linear"))), server.baseUrl());

        List<RawJob> jobs = source.fetch(REQUEST);

        assertThat(jobs).hasSize(1);
        RawJob job = jobs.get(0);
        assertThat(job.source()).isEqualTo("ashby");
        assertThat(job.sourceJobId()).isEqualTo("abc-1");
        assertThat(job.title()).isEqualTo("Software Engineer");
        assertThat(job.company()).isEqualTo("linear");
        assertThat(job.location()).isEqualTo("Bengaluru, India");
        assertThat(job.remote()).isTrue();
        assertThat(job.postedAt()).isEqualTo(Instant.parse("2026-12-10T08:00:00Z"));
        assertThat(job.applyUrl()).isEqualTo("https://jobs.ashbyhq.com/linear/abc-1/application");
        assertThat(job.employmentType()).isEqualTo("full-time");
        assertThat(job.description()).isEqualTo("Java Spring Boot Microservices");
    }
}
