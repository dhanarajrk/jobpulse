package com.jobpulse.jobs;

import com.jobpulse.common.Scope;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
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
            "created":"2026-12-10T08:00:00Z","contract_type":"permanent"}]}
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
        return new AdzunaSource(appId, appKey, server.baseUrl(), new Resilience(), queries);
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
    void fetchesOneCallPerGeneratedQuery() {
        server.stubFor(get(urlMatching("/v1/api/jobs/in/search/1.*")).willReturn(okJson(FIXTURE)));

        List<RawJob> jobs = source("app", "key", new QueryGenerator())
                .fetch(request(List.of("Java", "Spring Boot")));

        assertThat(jobs).hasSize(8);
        server.verify(8, getRequestedFor(urlPathEqualTo("/v1/api/jobs/in/search/1")));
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
