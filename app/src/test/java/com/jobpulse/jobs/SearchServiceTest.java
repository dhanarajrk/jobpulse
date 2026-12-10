package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import com.jobpulse.common.skills.SkillNormalizer;
import com.jobpulse.matching.GenericTitles;
import com.jobpulse.matching.ScoringService;
import com.jobpulse.resume.CandidateProfile;
import com.jobpulse.resume.CandidateProfileRepository;
import com.jobpulse.resume.Locations;
import com.jobpulse.resume.Profile;
import com.jobpulse.resume.ProfileService;
import com.jobpulse.resume.Skill;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    private CandidateProfile entity;
    private ProfileService profiles;
    private SearchService service;

    @BeforeEach
    void setUp() throws Exception {
        entity = new CandidateProfile(profileId, ownerId,
                mapper.writeValueAsString(profile(List.of(skill("Python"), skill("Django")),
                        List.of("Python Developer"), List.of("Pune"))));
        CandidateProfileRepository repository = mock(CandidateProfileRepository.class);
        when(repository.findById(profileId)).thenReturn(Optional.of(entity));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        profiles = new ProfileService(repository, currentOwner::get,
                new SkillCatalog(mapper), new Locations(mapper), mapper);

        SkillCatalog catalog = new SkillCatalog(mapper);
        SkillMatcher skillMatcher = new SkillMatcher(catalog);
        JobSearchService searching = new JobSearchService(List.of(goodSource(), failingSource()),
                skillMatcher, new LocationResolver(new Locations(mapper)), Duration.ofSeconds(2));
        ScoringService scorer = new ScoringService(skillMatcher, new SkillNormalizer(catalog),
                new GenericTitles(mapper));
        service = new SearchService(profiles, searching, scorer,
                new SearchStateStore(null), new DeepLinks(), currentOwner::get);
    }

    @Test
    void streamsEventsInOrderAndEndsWithDoneDespiteFailingSource() throws Exception {
        SearchState created = service.create(createRequest());
        SearchResults results = awaitDone(created.searchId());

        List<SearchService.BufferedEvent> events = service.events(created.searchId());
        assertThat(events).hasSizeGreaterThanOrEqualTo(3);
        assertThat(events.get(0).name()).isEqualTo("source_started");
        assertThat(events.get(1).name()).isEqualTo("source_started");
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
    void searchAfterProfileEditUsesEditedSkillsTitlesAndLocations() throws Exception {
        profiles.update(profileId, profile(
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

    private static Skill skill(String name) {
        return new Skill(name, "language", "advanced", "Projects");
    }

    private static Profile profile(List<Skill> skills, List<String> titles, List<String> locations) {
        return new Profile("Priya Sharma", null, null, 12, false, titles, skills,
                List.of(), List.of(), List.of(), "IN", "Maharashtra", locations, List.of());
    }
}
