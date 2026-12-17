package com.jobpulse.jobs;

import com.jobpulse.common.Scope;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AdzunaSourceTest {

    private static final String FIXTURE = """
            {"count":1,"results":[{"id":"adz-1","title":"Software Engineer",
            "company":{"display_name":"Acme"},
            "location":{"display_name":"Bengaluru, Karnataka"},
            "description":"Java and Spring Boot","redirect_url":"https://www.adzuna.in/jobs/adz-1",
            "created":"2026-12-10T08:00:00Z","contract_type":"permanent","contract_time":"full_time"}]}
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

    private AdzunaSource source(String appId, String appKey, QueryGenerator queries) {
        // Mirrors the production no-arg constructor: quota failures are neither retried nor counted.
        return new AdzunaSource(appId, appKey, server.baseUrl(),
                new Resilience(Duration.ofSeconds(15), true), queries);
    }

    private static SearchRequest request() {
        return request(List.of("Java"));
    }

    private static SearchRequest request(List<String> skills) {
        return new SearchRequest("IN", Scope.STATE, "Karnataka", List.of("Bengaluru"), 7,
                false, false, List.of("Software Engineer"), skills, 12, false);
    }

    @Test
    void mapsAdzunaResponseToRawJobs() {
        server.stubFor(get(urlPathEqualTo("/v1/api/jobs/in/search/1"))
                .withQueryParam("app_id", equalTo("app"))
                .withQueryParam("app_key", equalTo("key"))
                .withQueryParam("what", equalTo("Software Engineer Java"))
                .withQueryParam("where", equalTo("Karnataka"))
                .withQueryParam("distance", equalTo("400"))
                .withQueryParam("results_per_page", equalTo("50"))
                .withQueryParam("max_days_old", equalTo("7"))
                .willReturn(okJson(FIXTURE)));

        List<RawJob> jobs = source("app", "key", new QueryGenerator(List.of())).fetch(request());

        assertThat(jobs).hasSize(1);
        RawJob job = jobs.get(0);
        assertThat(job.source()).isEqualTo("adzuna");
        assertThat(job.sourceJobId()).isEqualTo("adz-1");
        assertThat(job.title()).isEqualTo("Software Engineer");
        assertThat(job.company()).isEqualTo("Acme");
        assertThat(job.location()).isEqualTo("Bengaluru, Karnataka");
        assertThat(job.applyUrl()).isEqualTo("https://www.adzuna.in/jobs/adz-1");
        assertThat(job.description()).isEqualTo("Java and Spring Boot");
        assertThat(job.postedAt()).isEqualTo(Instant.parse("2026-12-10T08:00:00Z"));
        assertThat(job.employmentType()).isEqualTo("full-time");
    }

    @Test
    void fetchesExactlyOneCallPerSearch() {
        // The free tier allows only 25 requests: one page (best query) per search, never one per query.
        server.stubFor(get(urlPathEqualTo("/v1/api/jobs/in/search/1"))
                .withQueryParam("what", equalTo("Software Engineer Java"))
                .willReturn(okJson(FIXTURE)));

        List<RawJob> jobs = source("app", "key", new QueryGenerator())
                .fetch(request(List.of("Java", "Spring Boot")));

        assertThat(jobs).hasSize(1);
        server.verify(1, getRequestedFor(urlPathEqualTo("/v1/api/jobs/in/search/1")));
    }

    @Test
    void countryScopeSendsNoWhereOrDistance() {
        server.stubFor(get(urlMatching("/v1/api/jobs/in/search/1.*")).willReturn(okJson(FIXTURE)));
        SearchRequest countryWide = new SearchRequest("IN", Scope.COUNTRY, "Karnataka",
                List.of("Bengaluru"), 7, false, false, List.of("Software Engineer"), List.of("Java"), 12, false);

        source("app", "key", new QueryGenerator(List.of())).fetch(countryWide);

        String url = server.findAll(getRequestedFor(urlPathEqualTo("/v1/api/jobs/in/search/1")))
                .get(0).getUrl();
        assertThat(url).doesNotContain("where=").doesNotContain("distance=");
    }

    @Test
    void quotaFailureIsNotRetried() {
        server.stubFor(get(urlMatching("/v1/api/jobs/in/search/1.*")).willReturn(aResponse().withStatus(429)));

        List<RawJob> jobs = source("app", "key", new QueryGenerator(List.of())).fetch(request());

        assertThat(jobs).isEmpty();
        server.verify(1, getRequestedFor(urlPathEqualTo("/v1/api/jobs/in/search/1")));
    }

    @Test
    void disabledWithoutKeysOrForUnsupportedCountry() {
        assertThat(source(null, null, new QueryGenerator()).supports(request())).isFalse();
        assertThat(source("app", null, new QueryGenerator()).fetch(request())).isEmpty();

        SearchRequest japan = new SearchRequest("JP", null, null, null, 0, false, false, null, null, 0, false);
        AdzunaSource source = source("app", "key", new QueryGenerator());
        assertThat(source.supports(japan)).isFalse();
        assertThat(source.fetch(japan)).isEmpty();
        server.verify(0, getRequestedFor(urlPathEqualTo("/v1/api/jobs/in/search/1")));
    }
}
