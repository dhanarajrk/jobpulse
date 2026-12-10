package com.jobpulse.notify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.jobs.CreateSearchRequest;
import com.jobpulse.jobs.Job;
import com.jobpulse.jobs.JobSearchService;
import com.jobpulse.matching.ScoreBreakdown;
import com.jobpulse.matching.ScoreComponents;
import com.jobpulse.matching.Scorer;
import com.jobpulse.matching.ScoredJob;
import com.jobpulse.resume.Profile;
import com.jobpulse.resume.Skill;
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
import org.mockito.ArgumentCaptor;

class DigestServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T07:30:00Z");
    private static final Map<String, Double> SCORES = Map.of("j1", 80.0, "j2", 30.0, "j3", 90.0);

    private final Map<UUID, SavedSearch> searches = new HashMap<>();
    private final Set<String> sentJobIds = new HashSet<>();
    private JobSearchService jobSearchService;
    private DigestMailer mailer;
    private DigestService service;
    private SavedSearch saved;

    private Job job(String id) {
        return new Job(id, "test", "Java Developer", "Acme", "Pune, India", "IN", "Maharashtra", "Pune",
                false, "full-time", null, "", "https://example.com/" + id, NOW, NOW, List.of("Java"));
    }

    @BeforeEach
    void setUp() throws Exception {
        SavedSearchRepository searchRepo = mock(SavedSearchRepository.class);
        DigestLogRepository logRepo = mock(DigestLogRepository.class);
        when(searchRepo.save(any())).thenAnswer(inv -> {
            SavedSearch s = inv.getArgument(0);
            searches.put(s.getId(), s);
            return s;
        });
        when(searchRepo.findDueDigests(any())).thenAnswer(inv -> {
            Instant cutoff = inv.getArgument(0);
            return searches.values().stream()
                    .filter(s -> s.isDigestEnabled()
                            && (s.getLastRunAt() == null || s.getLastRunAt().isBefore(cutoff)))
                    .toList();
        });
        when(logRepo.findJobIdsBySavedSearchId(any())).thenAnswer(inv -> Set.copyOf(sentJobIds));
        when(logRepo.saveAll(any())).thenAnswer(inv -> {
            Iterable<DigestLog> logs = inv.getArgument(0);
            logs.forEach(l -> sentJobIds.add(l.getId().getJobId()));
            return logs;
        });

        jobSearchService = mock(JobSearchService.class);
        when(jobSearchService.search(any())).thenReturn(List.of(job("j1"), job("j2"), job("j3")));

        Scorer scorer = mock(Scorer.class);
        when(scorer.rank(any(), any(), any())).thenAnswer(inv -> {
            List<Job> jobs = inv.getArgument(1);
            return jobs.stream().map(j -> new ScoredJob(j, SCORES.get(j.id()),
                    new ScoreBreakdown(new ScoreComponents(0, 0, 0, 0, 0), List.of(), List.of()), List.of()))
                    .toList();
        });

        mailer = mock(DigestMailer.class);
        ObjectMapper mapper = new ObjectMapper();
        Profile snapshot = new Profile("Test User", null, "Java dev", 24, false,
                List.of("Java Developer"), List.of(new Skill("Java", "language", "advanced", "x")),
                List.of(), List.of(), List.of(), "IN", "Maharashtra", List.of("Pune"), List.of());
        String params = mapper.writeValueAsString(new CreateSearchRequest(UUID.randomUUID(), 7, "IN",
                "Maharashtra", List.of("Pune"), "city", true, false, false, false));
        saved = new SavedSearch(UUID.randomUUID(), UUID.randomUUID(), "me@example.com", "Java jobs",
                mapper.writeValueAsString(snapshot), params, true);
        searches.put(saved.getId(), saved);

        NotifyProperties props = new NotifyProperties("http://localhost:5173", "digest@localhost", 50, "test-secret");
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new DigestService(searchRepo, logRepo, jobSearchService, scorer, mailer,
                new UnsubscribeTokenService(props, clock), props, mapper, clock);
    }

    @Test
    void sendsOnlyNewJobsAtOrAboveMinScoreAndRecordsThem() {
        service.runOne(saved);

        ArgumentCaptor<List<ScoredJob>> jobs = ArgumentCaptor.forClass(List.class);
        verify(mailer, times(1)).send(any(), jobs.capture(), any());
        assertEquals(Set.of("j1", "j3"), Set.copyOf(jobs.getValue().stream().map(s -> s.job().id()).toList()));
        assertEquals(Set.of("j1", "j3"), sentJobIds);
        assertEquals(NOW, saved.getLastRunAt());
    }

    @Test
    void neverSendsSameJobTwice() {
        service.runOne(saved);
        service.runOne(saved);
        verify(mailer, times(1)).send(any(), any(), any());
    }

    @Test
    void atMostOneDigestPerSearchPerDay() {
        service.runDueDigests();
        service.runDueDigests();
        verify(mailer, times(1)).send(any(), any(), any());
        assertTrue(saved.getLastRunAt() != null);
    }
}
