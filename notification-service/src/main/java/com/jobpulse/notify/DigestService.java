package com.jobpulse.notify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.dto.CreateSearchRequest;
import com.jobpulse.common.dto.InternalSearchRequest;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.ScoredJobDto;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Digest step 1 (spec 21.3): the scheduler publishes digest.requested via {@link #publishDueDigests()};
 * the worker in {@link DigestWorkerService} calls job-aggregator and publishes email.send.
 * Mailing and digest_log recording happen in {@link EmailWorkerService}.
 */
@Service
public class DigestService {

    private static final Logger log = LoggerFactory.getLogger(DigestService.class);
    private static final Duration DUE_AFTER = Duration.ofHours(20);

    private final SavedSearchRepository searches;
    private final DigestLogRepository digestLogs;
    private final JobSearchClient jobSearchClient;
    private final DigestPublisher publisher;
    private final NotifyProperties props;
    private final ObjectMapper mapper;
    private final Clock clock;

    public DigestService(SavedSearchRepository searches, DigestLogRepository digestLogs,
            JobSearchClient jobSearchClient, DigestPublisher publisher,
            NotifyProperties props, ObjectMapper mapper, Clock clock) {
        this.searches = searches;
        this.digestLogs = digestLogs;
        this.jobSearchClient = jobSearchClient;
        this.publisher = publisher;
        this.props = props;
        this.mapper = mapper;
        this.clock = clock;
    }

    /** Every enabled search not run in the last 20 hours gets a digest.requested message; failures are per-search. */
    public void publishDueDigests() {
        Instant now = clock.instant();
        for (SavedSearch search : searches.findDueDigests(now.minus(DUE_AFTER))) {
            try {
                publisher.publishDigestRequested(search.getId());
            } catch (RuntimeException e) {
                log.warn("Digest publish failed for a saved search: {}", e.getClass().getSimpleName());
            }
        }
    }

    /** Fresh, well-scored, not-yet-sent jobs for one search (runs the aggregator search for the last day). */
    public List<ScoredJobDto> findFreshJobs(SavedSearch search) {
        ProfileDto snapshot = read(search.getProfileSnapshot(), ProfileDto.class);
        CreateSearchRequest params = read(search.getSearchParams(), CreateSearchRequest.class);
        String country = firstNonBlank(params.country(), snapshot.country(), "IN").strip().toUpperCase(Locale.ROOT);
        String state = firstNonBlank(params.state(), snapshot.state(), null);
        List<String> locations = params.locations() == null || params.locations().isEmpty()
                ? snapshot.preferredLocations() : params.locations();
        var request = new InternalSearchRequest(snapshot, country, state, locations, params.scope(),
                params.remoteOk(), params.includeGlobalRemote(), params.includeSeniorRoles());

        List<ScoredJobDto> ranked = jobSearchClient.run(search.getOwnerId(), request);
        Set<String> alreadySent = digestLogs.findJobIdsBySavedSearchId(search.getId());
        return ranked.stream()
                .filter(scored -> scored.score() >= props.minScore()
                        && !alreadySent.contains(scored.id()))
                .limit(10)
                .toList();
    }

    private <T> T read(String json, Class<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalStateException("Could not read saved search data", e);
        }
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
