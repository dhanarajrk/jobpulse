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
 * Runs one saved search against the last day of jobs and emails only new, well-scored matches (spec 21.3).
 * The search itself runs in job-aggregator-service (POST /internal/searches/run, B1); only the
 * snapshot, dedupe log and mailing stay here.
 */
@Service
public class DigestService {

    private static final Logger log = LoggerFactory.getLogger(DigestService.class);
    private static final Duration DUE_AFTER = Duration.ofHours(20);

    private final SavedSearchRepository searches;
    private final DigestLogRepository digestLogs;
    private final JobSearchClient jobSearchClient;
    private final DigestMailer mailer;
    private final UnsubscribeTokenService tokens;
    private final NotifyProperties props;
    private final ObjectMapper mapper;
    private final Clock clock;

    public DigestService(SavedSearchRepository searches, DigestLogRepository digestLogs,
            JobSearchClient jobSearchClient, DigestMailer mailer,
            UnsubscribeTokenService tokens, NotifyProperties props, ObjectMapper mapper, Clock clock) {
        this.searches = searches;
        this.digestLogs = digestLogs;
        this.jobSearchClient = jobSearchClient;
        this.mailer = mailer;
        this.tokens = tokens;
        this.props = props;
        this.mapper = mapper;
        this.clock = clock;
    }

    /** Every enabled search not run in the last 20 hours; one failure never stops the others. */
    public void runDueDigests() {
        Instant now = clock.instant();
        for (SavedSearch search : searches.findDueDigests(now.minus(DUE_AFTER))) {
            try {
                runOne(search, now);
            } catch (RuntimeException e) {
                log.warn("Digest run failed for a saved search: {}", e.getClass().getSimpleName());
            }
        }
    }

    public void runOne(SavedSearch search) {
        runOne(search, clock.instant());
    }

    void runOne(SavedSearch search, Instant now) {
        ProfileDto snapshot = read(search.getProfileSnapshot(), ProfileDto.class);
        CreateSearchRequest params = read(search.getSearchParams(), CreateSearchRequest.class);
        String country = firstNonBlank(params.country(), snapshot.country(), "IN").strip().toUpperCase(Locale.ROOT);
        String state = firstNonBlank(params.state(), snapshot.state(), null);
        List<String> locations = params.locations() == null || params.locations().isEmpty()
                ? snapshot.preferredLocations() : params.locations();
        // Digests always look back one day, whatever maxAgeDays the saved search was created with;
        // job-aggregator enforces that, this client only forwards the saved parameters.
        var request = new InternalSearchRequest(snapshot, country, state, locations, params.scope(),
                params.remoteOk(), params.includeGlobalRemote(), params.includeSeniorRoles());

        List<ScoredJobDto> ranked = jobSearchClient.run(search.getOwnerId(), request);
        Set<String> alreadySent = digestLogs.findJobIdsBySavedSearchId(search.getId());
        List<ScoredJobDto> fresh = ranked.stream()
                .filter(scored -> scored.score() >= props.minScore()
                        && !alreadySent.contains(scored.id()))
                .limit(10)
                .toList();

        if (!fresh.isEmpty()) {
            String unsubscribeUrl = props.appBaseUrl() + "/api/unsubscribe?token=" + tokens.createToken(search.getId());
            mailer.send(search, fresh, unsubscribeUrl);
            digestLogs.saveAll(fresh.stream()
                    .map(scored -> new DigestLog(search.getId(), scored.id(), now)).toList());
        }
        // Marked even when nothing was new, so a search can never be emailed twice in one day.
        search.markRun(now);
        searches.save(search);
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
