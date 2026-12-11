package com.jobpulse.notify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.dto.CreateSearchRequest;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.ScoredJobDto;
import com.jobpulse.common.dto.SkillDto;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DigestServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T07:30:00Z");
    private static final Map<String, Double> SCORES = Map.of("j1", 80.0, "j2", 30.0, "j3", 90.0);

    private final Map<UUID, SavedSearch> searches = new HashMap<>();
    private final Set<String> sentJobIds = new HashSet<>();
    private DigestPublisher publisher;
    private DigestService service;
    private SavedSearch saved;

    private ScoredJobDto scored(String id) {
        return new ScoredJobDto(id, "test", "Java Developer", "Acme", "Pune, India", "IN", "Maharashtra", "Pune",
                false, "full-time", null, "", "https://example.com/" + id, NOW, NOW, List.of("Java"),
                SCORES.get(id), List.of(), List.of(), List.of());
    }

    @BeforeEach
    void setUp() throws Exception {
        SavedSearchRepository searchRepo = mock(SavedSearchRepository.class);
        DigestLogRepository logRepo = mock(DigestLogRepository.class);
        when(searchRepo.findDueDigests(any())).thenAnswer(inv -> {
            Instant cutoff = inv.getArgument(0);
            return searches.values().stream()
                    .filter(s -> s.isDigestEnabled()
                            && (s.getLastRunAt() == null || s.getLastRunAt().isBefore(cutoff)))
                    .toList();
        });
        when(logRepo.findJobIdsBySavedSearchId(any())).thenAnswer(inv -> Set.copyOf(sentJobIds));

        JobSearchClient jobSearchClient = mock(JobSearchClient.class);
        when(jobSearchClient.run(any(), any())).thenReturn(List.of(scored("j1"), scored("j2"), scored("j3")));

        publisher = mock(DigestPublisher.class);
        ObjectMapper mapper = new ObjectMapper();
        ProfileDto snapshot = new ProfileDto("Test User", 24, false, List.of("Java Developer"),
                List.of(new SkillDto("Java", "language", "advanced", "x")),
                "IN", "Maharashtra", List.of("Pune"), List.of());
        String params = mapper.writeValueAsString(new CreateSearchRequest(UUID.randomUUID(), 7, "IN",
                "Maharashtra", List.of("Pune"), "city", true, false, false, false));
        saved = new SavedSearch(UUID.randomUUID(), UUID.randomUUID(), "me@example.com", "Java jobs",
                mapper.writeValueAsString(snapshot), params, true);
        searches.put(saved.getId(), saved);

        NotifyProperties props = new NotifyProperties("http://localhost:5173", "digest@localhost", 50, "test-secret");
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new DigestService(searchRepo, logRepo, jobSearchClient, publisher, props, mapper, clock);
    }

    @Test
    void findFreshJobsKeepsOnlyNewJobsAtOrAboveMinScore() {
        List<ScoredJobDto> fresh = service.findFreshJobs(saved);
        assertEquals(Set.of("j1", "j3"), Set.copyOf(fresh.stream().map(ScoredJobDto::id).toList()));
    }

    @Test
    void findFreshJobsNeverReturnsAlreadySentJobs() {
        sentJobIds.addAll(Set.of("j1", "j3"));
        assertEquals(List.of(), service.findFreshJobs(saved));
    }

    @Test
    void publishDueDigestsPublishesOncePerDueSearchPerDay() {
        service.publishDueDigests();
        verify(publisher, times(1)).publishDigestRequested(saved.getId());
        // Once the worker has run it marks lastRunAt; simulate that, then the search is no longer due.
        saved.markRun(NOW);
        service.publishDueDigests();
        verify(publisher, times(1)).publishDigestRequested(saved.getId());
    }
}
