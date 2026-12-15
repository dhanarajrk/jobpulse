package com.jobpulse.jobs;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

class JSearchSourceTest {

    private static final SearchRequest REQUEST = new SearchRequest("IN", null, "Karnataka",
            List.of("Bengaluru"), 7, false, false,
            List.of("Software Engineer", "Frontend Developer"), List.of("Java", "React"), 0, true);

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
    void runsAllQueriesFollowsCursorTrimsKeyAndNeverSendsJobRequirements() {
        String pageOne = """
                {"data":{"jobs":[{"job_id":"j1","job_title":"Software Engineer",
                "employer_name":"Acme","job_location":"Bengaluru, Karnataka, India",
                "job_is_remote":true,"job_posted_at_timestamp":1765353600,
                "job_apply_link":"https://example.com/apply/j1",
                "job_description":"Build APIs with Java","job_employment_type":"Full-time"}],
                "cursor":"c2"}}
                """;
        // Page 2 repeats j1 (dedupe by job_id) and adds an adjacent-title job; no cursor ends paging.
        String pageTwo = """
                {"data":{"jobs":[
                {"job_id":"j1","job_title":"Software Engineer","employer_name":"Acme",
                 "job_location":"Bengaluru, Karnataka, India","job_posted_at_timestamp":1765353600,
                 "job_apply_link":"https://example.com/apply/j1","job_description":"Build APIs with Java"},
                {"job_id":"j2","job_title":"Frontend Developer","employer_name":"Globex",
                 "job_city":"Bengaluru","job_state":"Karnataka","job_country":"India",
                 "job_posted_at_datetime_utc":"2026-01-01T00:00:00Z",
                 "job_apply_link":"https://example.com/apply/j2","job_description":"React UI work"}]}}
                """;
        server.stubFor(get(urlPathEqualTo("/jsearch/search-v2")).atPriority(1)
                .withHeader("x-api-key", equalTo("test-key"))
                .withQueryParam("cursor", equalTo("c2"))
                .willReturn(okJson(pageTwo)));
        server.stubFor(get(urlPathEqualTo("/jsearch/search-v2")).atPriority(5)
                .withHeader("x-api-key", equalTo("test-key"))
                .withQueryParam("date_posted", equalTo("week"))
                .withQueryParam("country", equalTo("in"))
                .willReturn(okJson(pageOne)));
        // Empty generic titles keep the query list short; the key is deliberately untrimmed.
        JSearchSource source = new JSearchSource(" test-key ", server.baseUrl(), new Resilience(),
                new QueryGenerator(List.of()));

        List<RawJob> jobs = source.fetch(REQUEST);

        assertThat(jobs).extracting(RawJob::sourceJobId).contains("j1");
        RawJob first = jobs.stream().filter(job -> job.sourceJobId().equals("j1")).findFirst().orElseThrow();
        assertThat(first.source()).isEqualTo("jsearch");
        assertThat(first.title()).isEqualTo("Software Engineer");
        assertThat(first.company()).isEqualTo("Acme");
        assertThat(first.location()).isEqualTo("Bengaluru, Karnataka, India");
        assertThat(first.remote()).isTrue();
        assertThat(first.postedAt()).isEqualTo(Instant.ofEpochSecond(1765353600L));
        assertThat(first.applyUrl()).isEqualTo("https://example.com/apply/j1");
        assertThat(first.employmentType()).isEqualTo("full-time");
        assertThat(first.experienceHint()).isNull();

        List<LoggedRequest> requests = server.findAll(RequestPatternBuilder.allRequests());
        assertThat(requests).isNotEmpty();
        assertThat(requests).allSatisfy(request -> {
            assertThat(request.getHeader("x-api-key")).isEqualTo("test-key");
            assertThat(request.getQueryParams()).doesNotContainKey("job_requirements");
        });
        // Multi-query expansion: distinct queries, a seniority-synonym query, cursor follow-up.
        assertThat(requests.stream().map(r -> r.queryParameter("query").firstValue()).distinct().count()).isGreaterThan(2);
        assertThat(requests).anyMatch(r -> "entry level Frontend Developer Bengaluru"
                .equals(r.queryParameter("query").firstValue()));
        assertThat(requests).noneMatch(r -> r.getQueryParams().containsKey("cursor"));
    }

    @Test
    void stopsPaginatingAfterSecondPagePerQuery() {
        // Every page hands back a fresh cursor; the per-query cap must stop paging anyway.
        server.stubFor(get(urlPathEqualTo("/jsearch/search-v2")).atPriority(1)
                .withQueryParam("cursor", equalTo("c3"))
                .willReturn(okJson("{\"data\":{\"jobs\":[{\"job_id\":\"j3\"}],\"cursor\":\"c4\"}}")));
        server.stubFor(get(urlPathEqualTo("/jsearch/search-v2")).atPriority(2)
                .withQueryParam("cursor", equalTo("c2"))
                .willReturn(okJson("{\"data\":{\"jobs\":[{\"job_id\":\"j2\"}],\"cursor\":\"c3\"}}")));
        server.stubFor(get(urlPathEqualTo("/jsearch/search-v2")).atPriority(5)
                .willReturn(okJson("{\"data\":{\"jobs\":[{\"job_id\":\"j1\"}],\"cursor\":\"c2\"}}")));
        JSearchSource source = new JSearchSource("test-key", server.baseUrl(), new Resilience(),
                new QueryGenerator(List.of()));

        List<RawJob> jobs = source.fetch(REQUEST);

        assertThat(jobs).extracting(RawJob::sourceJobId).contains("j1");
        assertThat(server.findAll(RequestPatternBuilder.allRequests()))
                .noneMatch(r -> r.getQueryParams().containsKey("cursor")
                        && r.queryParameter("cursor").values().contains("c3"));
    }

    @Test
    void cursorOfReadsEnvelopeAndToleratesMissingCursor() {
        assertThat(JSearchSource.cursorOf("{\"data\":{\"jobs\":[],\"cursor\":\"c9\"}}")).isEqualTo("c9");
        assertThat(JSearchSource.cursorOf("{\"data\":{\"jobs\":[]}}")).isNull();
        assertThat(JSearchSource.cursorOf("{\"data\":[]}")).isNull();
        assertThat(JSearchSource.cursorOf("not json")).isNull();
    }

    @Test
    void rotatesToSecondKeyWhenPrimaryQuotaExhausted() {
        // Primary key is out of monthly quota (429); the same page must succeed on the second key.
        server.stubFor(get(urlPathEqualTo("/jsearch/search-v2")).atPriority(1)
                .withHeader("x-api-key", equalTo("primary-key"))
                .willReturn(aResponse().withStatus(429)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"message\":\"You have exceeded the MONTHLY quota for this API\"}")));
        server.stubFor(get(urlPathEqualTo("/jsearch/search-v2")).atPriority(5)
                .withHeader("x-api-key", equalTo("second-key"))
                .willReturn(okJson("{\"data\":{\"jobs\":[{\"job_id\":\"j1\",\"job_title\":\"Software Engineer\","
                        + "\"employer_name\":\"Acme\",\"job_description\":\"Java work\"}]}}")));
        JSearchSource source = new JSearchSource(List.of(" primary-key ", "second-key"), server.baseUrl(),
                new Resilience(), new QueryGenerator(List.of()));

        List<RawJob> jobs = source.fetch(REQUEST);

        assertThat(jobs).extracting(RawJob::sourceJobId).contains("j1");
        List<LoggedRequest> requests = server.findAll(RequestPatternBuilder.allRequests());
        assertThat(requests).anyMatch(r -> "primary-key".equals(r.getHeader("x-api-key")));
        assertThat(requests).anyMatch(r -> "second-key".equals(r.getHeader("x-api-key")));
    }

    @Test
    void quotaExhaustedDetects429AndQuotaBodiesOnly() {
        assertThat(JSearchSource.quotaExhausted(new HttpClientErrorException(
                HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests"))).isTrue();
        assertThat(JSearchSource.quotaExhausted(new RuntimeException("wrapped",
                new HttpClientErrorException(HttpStatus.FORBIDDEN, "Forbidden") {
                    @Override
                    public String getResponseBodyAsString() {
                        return "{\"message\":\"exceeded the MONTHLY quota\"}";
                    }
                }))).isTrue();
        assertThat(JSearchSource.quotaExhausted(new HttpClientErrorException(
                HttpStatus.BAD_REQUEST, "Bad Request"))).isFalse();
        assertThat(JSearchSource.quotaExhausted(new RuntimeException("boom"))).isFalse();
    }

    @Test
    void quotaFailuresAreNotRetriedWhenResilienceIgnoresQuota() {
        AtomicInteger attempts = new AtomicInteger();
        Supplier<String> alwaysQuota = () -> {
            attempts.incrementAndGet();
            throw new HttpClientErrorException(HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests");
        };
        Resilience lenient = new Resilience(Duration.ofSeconds(5), true);
        assertThatThrownBy(() -> lenient.call("quota-skip", alwaysQuota))
                .isInstanceOf(HttpClientErrorException.class);
        assertThat(attempts.get()).isEqualTo(1);

        attempts.set(0);
        Resilience strict = new Resilience(Duration.ofSeconds(5));
        assertThatThrownBy(() -> strict.call("quota-retry", alwaysQuota))
                .isInstanceOf(HttpClientErrorException.class);
        assertThat(attempts.get()).isEqualTo(3);
    }

    @Test
    void unsupportedWithoutApiKey() {
        JSearchSource source = new JSearchSource("  ", server.baseUrl(), new Resilience());
        assertThat(source.supports(REQUEST)).isFalse();
        assertThat(source.fetch(REQUEST)).isEmpty();
    }
}
