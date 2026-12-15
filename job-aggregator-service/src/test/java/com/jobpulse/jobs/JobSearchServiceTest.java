package com.jobpulse.jobs;

import com.jobpulse.common.Scope;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import com.jobpulse.common.Locations;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JobSearchServiceTest {

    private static final List<String> SKILLS = List.of("Java", "Spring Boot", "Microservices");
    private static final String DESCRIPTION = "Java Spring Boot Microservices";

    private WireMockServer server;
    private SkillMatcher skillMatcher;
    private LocationResolver locationResolver;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.start();
        skillMatcher = new SkillMatcher(new SkillCatalog(new ObjectMapper()));
        locationResolver = new LocationResolver(new Locations(new ObjectMapper()));
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    private JobSearchService service(List<JobSource> sources, Duration timeout) {
        return new JobSearchService(sources, skillMatcher, locationResolver, timeout);
    }

    private static SearchRequest request() {
        return request(36, false, false, Scope.COUNTRY, null, List.of());
    }

    private static SearchRequest request(int months, boolean global, boolean senior, Scope scope, String state,
            List<String> locations) {
        return new SearchRequest("IN", scope, state, locations, 7, global, senior,
                List.of("Software Engineer"), SKILLS, months, months == 0);
    }

    private static RawJob raw(String id, String title, String location, String hint, Instant postedAt,
            String applyUrl) {
        return raw(id, title, location, hint, postedAt, applyUrl, DESCRIPTION);
    }

    private static RawJob raw(String id, String title, String location, String hint, Instant postedAt,
            String applyUrl, String description) {
        return new RawJob("test", id, title, "Acme", location, false, postedAt, applyUrl, description, null, hint);
    }

    private static JobSource source(String id, List<RawJob> jobs) {
        return new JobSource() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public boolean supports(SearchRequest request) {
                return true;
            }

            @Override
            public List<RawJob> fetch(SearchRequest request) {
                return jobs;
            }
        };
    }

    @Test
    void returnsNormalizedFreshJobsFromBothMockedSources() {
        Instant posted = Instant.now().minus(Duration.ofHours(1)).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        String greenhouse = """
                {"jobs":[{"id":777,"title":"Software Engineer","company_name":"Airbnb",
                "location":{"name":"Bengaluru, India"},
                "absolute_url":"https://boards.greenhouse.io/airbnb/jobs/777",
                "first_published":"%s",
                "content":"&amp;lt;p&amp;gt;Java Spring Boot Microservices&amp;lt;/p&amp;gt;"}]}
                """.formatted(posted.toString());
        String lever = """
                [{"id":"lever-777","text":"Software Engineer",
                "categories":{"location":"Bengaluru, India","commitment":"Full-time"},
                "workplaceType":"on-site","createdAt":%d,
                "applyUrl":"https://jobs.lever.co/spotify/lever-777",
                "descriptionPlain":"Java Spring Boot Microservices"}]
                """.formatted(posted.toEpochMilli());
        server.stubFor(get(urlPathEqualTo("/v1/boards/airbnb/jobs"))
                .withQueryParam("content", equalTo("true")).willReturn(okJson(greenhouse)));
        server.stubFor(get(urlPathEqualTo("/v0/postings/spotify"))
                .withQueryParam("mode", equalTo("json")).willReturn(okJson(lever)));
        List<JobSource> sources = List.of(
                new GreenhouseSource(new Resilience(), new Companies(Map.of("greenhouse", List.of("airbnb"))),
                        server.baseUrl()),
                new LeverSource(new Resilience(), new Companies(Map.of("lever", List.of("spotify"))),
                        server.baseUrl()));

        List<Job> jobs = service(sources, Duration.ofSeconds(2)).search(request());

        assertThat(jobs).hasSize(2);
        assertThat(jobs).extracting(Job::source).containsExactlyInAnyOrder("greenhouse", "lever");
        assertThat(jobs).allSatisfy(job -> {
            assertThat(job.country()).isEqualTo("IN");
            assertThat(job.description()).isEqualTo(DESCRIPTION);
            assertThat(job.skillsDetected()).contains("Java", "Spring Boot", "Microservices");
            assertThat(job.postedAt()).isEqualTo(posted);
            assertThat(job.id()).isNotBlank();
        });
    }

    @Test
    void keepsFreshAndUndatedJobsButDropsOldOnes() {
        Instant now = Instant.now();
        List<JobSource> sources = List.of(source("test", List.of(
                raw("fresh", "Engineer A", "Bengaluru", null, now.minus(Duration.ofHours(1)), null),
                raw("old", "Engineer B", "Bengaluru", null, now.minus(Duration.ofDays(8)), null),
                raw("unknown", "Engineer C", "Bengaluru", null, null, null))));

        List<Job> jobs = service(sources, Duration.ofSeconds(2)).search(request());

        assertThat(jobs).extracting(Job::description).hasSize(2);
    }

    @Test
    void dedupeKeepsNewestAndPrefersOwnAtsLink() {
        JobNormalizer normalizer = new JobNormalizer(skillMatcher, locationResolver);
        Instant now = Instant.now();
        Job newer = normalizer.normalize(
                raw("new", "Software Engineer", "Bengaluru", null, now.minus(Duration.ofDays(1)),
                        "https://acme/new"), "IN");
        Job older = normalizer.normalize(
                raw("old", "Software Engineer", "Bengaluru", null, now.minus(Duration.ofDays(3)),
                        "https://acme/old"), "IN");

        assertThat(Dedupe.apply(List.of(older, newer))).containsExactly(newer);

        Instant same = now.minus(Duration.ofDays(1));
        Job noLink = normalizer.normalize(raw("no-link", "Software Engineer", "Bengaluru", null, same, null), "IN");
        Job ownLink = normalizer.normalize(
                raw("own-link", "Software Engineer", "Bengaluru", null, same, "https://acme/own"), "IN");

        assertThat(Dedupe.apply(List.of(noLink, ownLink))).containsExactly(ownLink);
    }

    @Test
    void oneTimingOutSourceDoesNotFailTheOther() {
        JobSource slow = new JobSource() {
            @Override
            public String id() {
                return "slow";
            }

            @Override
            public boolean supports(SearchRequest request) {
                return true;
            }

            @Override
            public List<RawJob> fetch(SearchRequest request) {
                try {
                    Thread.sleep(Duration.ofSeconds(2));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return List.of();
            }
        };
        JobSource fast = source("fast", List.of(
                raw("fast-1", "Software Engineer", "Bengaluru", null, Instant.now(), null)));

        long started = System.nanoTime();
        List<Job> jobs = service(List.of(slow, fast), Duration.ofMillis(200)).search(request());
        long elapsedMs = Duration.ofNanos(System.nanoTime() - started).toMillis();

        assertThat(jobs).extracting(Job::title).containsExactly("Software Engineer");
        assertThat(elapsedMs).isLessThan(1500);
    }

    @Test
    void slowProcessingDoesNotBlockStreamingForever() {
        CountDownLatch release = new CountDownLatch(1);
        // Slow fetch: the handle callback must run on the pool thread, not inline in the caller.
        JobSource fast = new JobSource() {
            @Override
            public String id() {
                return "fast";
            }

            @Override
            public boolean supports(SearchRequest request) {
                return true;
            }

            @Override
            public List<RawJob> fetch(SearchRequest request) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return List.of(raw("fast-1", "Software Engineer", "Bengaluru", null, Instant.now(), null));
            }
        };
        SourceListener blocking = new SourceListener() {
            @Override
            public void started(String source) {
            }

            @Override
            public void jobs(String source, List<Job> jobs) {
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            @Override
            public void error(String source, String message) {
            }
        };

        try {
            assertTimeoutPreemptively(Duration.ofSeconds(15),
                    () -> service(List.of(fast), Duration.ofSeconds(2)).searchStreaming(request(), blocking));
        } finally {
            release.countDown();
        }
    }

    @Test
    void filtersLocationsByCountryAndGlobalRemotePreference() {
        Instant now = Instant.now();
        List<JobSource> sources = List.of(source("test", List.of(
                raw("bangalore", "Engineer A", "Bengaluru, Karnataka", null, now, null),
                raw("us", "Engineer B", "San Francisco, CA", null, now, null),
                raw("remote-in", "Engineer C", "Remote - India", null, now, null),
                raw("worldwide", "Engineer D", "Remote - Worldwide", null, now, null))));

        assertThat(service(sources, Duration.ofSeconds(2)).search(request()))
                .extracting(Job::location)
                .containsExactlyInAnyOrder("Bengaluru, Karnataka", "Remote - India");
        assertThat(service(sources, Duration.ofSeconds(2)).search(request(36, true, false, Scope.COUNTRY, null,
                List.of())))
                .extracting(Job::location)
                .containsExactlyInAnyOrder("Bengaluru, Karnataka", "Remote - India", "Remote - Worldwide");
    }

    @Test
    void keepsGenericTitleWithMatchingSkillsAndDropsUnrelatedJob() {
        Instant now = Instant.now();
        List<JobSource> sources = List.of(source("test", List.of(
                raw("generic", "Software Engineer 1", "Bengaluru", null, now, null),
                raw("unrelated", "Janitor", "Bengaluru", null, now, null, "Cleaning floors"))));

        assertThat(service(sources, Duration.ofSeconds(2)).search(request()))
                .extracting(Job::title)
                .containsExactly("Software Engineer 1");
    }

    @Test
    void appliesExperienceGateUnlessSeniorRolesAreIncluded() {
        Instant now = Instant.now();
        List<JobSource> sources = List.of(source("test", List.of(
                raw("senior", "Senior Engineer", "Bengaluru", "3+ years", now, null),
                raw("junior", "Junior Engineer", "Bengaluru", null, now, null))));
        SearchRequest fresher = request(3, false, false, Scope.COUNTRY, null, List.of());

        assertThat(service(sources, Duration.ofSeconds(2)).search(fresher))
                .extracting(Job::title)
                .containsExactly("Junior Engineer");
        assertThat(service(sources, Duration.ofSeconds(2)).search(
                request(3, false, true, Scope.COUNTRY, null, List.of())))
                .extracting(Job::title)
                .containsExactlyInAnyOrder("Senior Engineer", "Junior Engineer");
    }
}
