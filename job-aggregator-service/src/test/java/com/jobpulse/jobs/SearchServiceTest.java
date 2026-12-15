package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.Locations;
import com.jobpulse.common.dto.CreateSearchRequest;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.ScoredJobDto;
import com.jobpulse.common.dto.SkillDto;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SearchServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();
    private final AtomicReference<UUID> currentOwner = new AtomicReference<>(ownerId);
    private final AtomicReference<SearchRequest> captured = new AtomicReference<>();
    private ProfileClient profiles;
    private SearchService service;
    private SimpleMeterRegistry registry;

    @BeforeEach
    void setUp() {
        profiles = mock(ProfileClient.class);
        when(profiles.fetch(profileId)).thenReturn(profile(List.of(skill("Python"), skill("Django")),
                List.of("Python Developer"), List.of("Pune")));

        SkillCatalog catalog = new SkillCatalog(mapper);
        SkillMatcher skillMatcher = new SkillMatcher(catalog);
        registry = new SimpleMeterRegistry();
        JobSearchService searching = new JobSearchService(List.of(goodSource(), failingSource()),
                skillMatcher, new LocationResolver(new Locations(mapper)), Duration.ofSeconds(2), null, registry);
        ScoringClient scoring = mock(ScoringClient.class);
        when(scoring.rank(any(), any(), anyList(), any())).thenAnswer(invocation -> {
            List<Job> jobs = invocation.getArgument(2);
            return jobs.stream().map(SearchServiceTest::scored).toList();
        });
        service = new SearchService(profiles, searching, scoring,
                new SearchStateStore(null), new DeepLinks(), currentOwner::get, registry);
    }

    private static ScoredJobDto scored(Job job) {
        return new ScoredJobDto(job.id(), job.source(), job.title(), job.company(), job.location(),
                job.country(), job.state(), job.city(), job.remote(), job.employmentType(),
                job.experienceHint(), job.description(), job.applyUrl(), job.postedAt(), job.fetchedAt(),
                job.skillsDetected(), 90.0, job.skillsDetected(), List.of(), List.of("matched"));
    }

    @Test
    void streamsEventsInOrderAndEndsWithDoneDespiteFailingSource() throws Exception {
        SearchState created = service.create(createRequest());
        SearchResults results = awaitDone(created.searchId());

        List<SearchService.BufferedEvent> events = service.events(created.searchId());
        assertThat(events).hasSizeGreaterThanOrEqualTo(3);
        // Sources run concurrently, so only the first event (a start) and the last (done) are ordered.
        assertThat(events.get(0).name()).isEqualTo("source_started");
        assertThat(events.get(events.size() - 1).name()).isEqualTo("done");
        assertThat(events.stream().map(SearchService.BufferedEvent::name))
                .contains("source_error", "jobs");
        @SuppressWarnings("unchecked")
        Map<String, Object> done = (Map<String, Object>) events.get(events.size() - 1).data();
        assertThat(done.get("totalJobs")).isEqualTo(1);
        assertThat(results.jobs()).hasSize(1);
        assertThat(results.jobs().get(0).description()).isEqualTo("Python Django REST APIs");
    }

    @Test
    void recordsFetchedErrorAndDurationMetrics() throws Exception {
        SearchState created = service.create(createRequest());
        awaitDone(created.searchId());

        assertThat(registry.find("jobs_fetched_total").tags("source", "good").counter().count()).isEqualTo(1.0);
        assertThat(registry.find("source_errors_total").tags("source", "failing").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.find("search_duration_seconds").timer().count()).isEqualTo(1);
    }

    @Test
    void searchAfterProfileEditUsesEditedSkillsTitlesAndLocations() throws Exception {
        when(profiles.fetch(profileId)).thenReturn(profile(
                List.of(skill("Java"), skill("Spring Boot")), List.of("Java Developer"),
                List.of("Bengaluru")));

        SearchState created = service.create(createRequest());
        awaitDone(created.searchId());

        assertThat(captured.get().requiredSkills()).containsExactly("Java", "Spring Boot");
        assertThat(captured.get().targetTitles()).containsExactly("Java Developer");
        assertThat(captured.get().locations()).containsExactly("Bengaluru");
        assertThat(new QueryGenerator().generate(captured.get()))
                .contains("Java Developer Java");
    }

    @Test
    void anotherOwnerGetsNotFound() throws Exception {
        SearchState created = service.create(createRequest());
        currentOwner.set(UUID.randomUUID());

        assertThatThrownBy(() -> service.results(created.searchId()))
                .isInstanceOf(SearchNotFoundException.class);
        assertThatThrownBy(() -> service.deeplinks(created.searchId()))
                .isInstanceOf(SearchNotFoundException.class);
        assertThatThrownBy(() -> service.stream(created.searchId()))
                .isInstanceOf(SearchNotFoundException.class);
    }

    @Test
    void deeplinksUseEditedProfileKeywordsAndLocation() throws Exception {
        SearchState created = service.create(createRequest());

        assertThat(service.deeplinks(created.searchId()))
                .anyMatch(link -> link.portal().equals("linkedin") && link.url().contains("Python"));
    }

    private SearchResults awaitDone(UUID searchId) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        SearchResults results;
        do {
            results = service.results(searchId);
            if (!SearchState.DONE.equals(results.status())) {
                Thread.sleep(10);
            }
        } while (!SearchState.DONE.equals(results.status()) && System.currentTimeMillis() < deadline);
        assertThat(results.status()).isEqualTo(SearchState.DONE);
        return results;
    }

    @Test
    void zeroMaxAgeDaysMeansAnyAge() {
        SearchState created = service.create(
                new CreateSearchRequest(profileId, 0, null, null, null, null, null, null, null, null));

        assertThat(created.maxAgeDays()).isZero();
    }

    private CreateSearchRequest createRequest() {
        return new CreateSearchRequest(profileId, null, null, null, null, null, null, null, null, null);
    }

    private JobSource goodSource() {
        return new JobSource() {
            @Override
            public String id() {
                return "good";
            }

            @Override
            public boolean supports(SearchRequest request) {
                return true;
            }

            @Override
            public List<RawJob> fetch(SearchRequest request) {
                captured.set(request);
                return List.of(new RawJob("good", "1", "Python Developer", "Acme", "Pune, Maharashtra",
                        false, Instant.now(), "https://acme/jobs/1", "Python Django REST APIs", null, null));
            }
        };
    }

    private static JobSource failingSource() {
        return new JobSource() {
            @Override
            public String id() {
                return "failing";
            }

            @Override
            public boolean supports(SearchRequest request) {
                return true;
            }

            @Override
            public List<RawJob> fetch(SearchRequest request) {
                throw new RuntimeException("boom");
            }
        };
    }

    private static SkillDto skill(String name) {
        return new SkillDto(name, "language", "advanced", "Projects");
    }

    private static ProfileDto profile(List<SkillDto> skills, List<String> titles, List<String> locations) {
        return new ProfileDto("Priya Sharma", 12, false, titles, skills,
                "IN", "Maharashtra", locations, List.of());
    }
}
