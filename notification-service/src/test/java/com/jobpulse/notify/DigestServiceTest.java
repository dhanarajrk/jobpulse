package com.jobpulse.notify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import org.mockito.ArgumentCaptor;

class DigestServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T07:30:00Z");
    private static final Map<String, Double> SCORES = Map.of("j1", 80.0, "j2", 30.0, "j3", 90.0);

    private final Map<UUID, SavedSearch> searches = new HashMap<>();
    private final Set<String> sentJobIds = new HashSet<>();
    private DigestMailer mailer;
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

        JobSearchClient jobSearchClient = mock(JobSearchClient.class);
        when(jobSearchClient.run(any(), any())).thenReturn(List.of(scored("j1"), scored("j2"), scored("j3")));

        mailer = mock(DigestMailer.class);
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
        service = new DigestService(searchRepo, logRepo, jobSearchClient, mailer,
                new UnsubscribeTokenService(props, clock), props, mapper, clock);
    }

    @Test
    void sendsOnlyNewJobsAtOrAboveMinScoreAndRecordsThem() {
        service.runOne(saved);

        ArgumentCaptor<List<ScoredJobDto>> jobs = ArgumentCaptor.forClass(List.class);
        verify(mailer, times(1)).send(any(), jobs.capture(), any());
        assertEquals(Set.of("j1", "j3"), Set.copyOf(jobs.getValue().stream().map(ScoredJobDto::id).toList()));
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
