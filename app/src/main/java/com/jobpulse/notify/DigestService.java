package com.jobpulse.notify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.jobs.CreateSearchRequest;
import com.jobpulse.jobs.Job;
import com.jobpulse.jobs.JobSearchService;
import com.jobpulse.jobs.Scope;
import com.jobpulse.jobs.SearchRequest;
import com.jobpulse.matching.Scorer;
import com.jobpulse.matching.ScoredJob;
import com.jobpulse.resume.Profile;
import com.jobpulse.resume.Skill;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Runs one saved search against the last day of jobs and emails only new, well-scored matches (spec 21.3).
 * shortcut: reuses the synchronous JobSearchService core instead of the SSE SearchService, which needs a
 * logged-in request context; move the shared core out only if a second caller ever appears.
 */
@Service
public class DigestService {

    private static final Logger log = LoggerFactory.getLogger(DigestService.class);
    private static final Duration DUE_AFTER = Duration.ofHours(20);

    private final SavedSearchRepository searches;
    private final DigestLogRepository digestLogs;
    private final JobSearchService jobSearchService;
    private final Scorer scorer;
    private final DigestMailer mailer;
    private final UnsubscribeTokenService tokens;
    private final NotifyProperties props;
    private final ObjectMapper mapper;
    private final Clock clock;

    public DigestService(SavedSearchRepository searches, DigestLogRepository digestLogs,
            JobSearchService jobSearchService, Scorer scorer, DigestMailer mailer,
            UnsubscribeTokenService tokens, NotifyProperties props, ObjectMapper mapper, Clock clock) {
        this.searches = searches;
        this.digestLogs = digestLogs;
        this.jobSearchService = jobSearchService;
        this.scorer = scorer;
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
        Profile snapshot = read(search.getProfileSnapshot(), Profile.class);
        CreateSearchRequest params = read(search.getSearchParams(), CreateSearchRequest.class);
        String country = firstNonBlank(params.country(), snapshot.country(), "IN").strip().toUpperCase(Locale.ROOT);
        String state = firstNonBlank(params.state(), snapshot.state(), null);
        List<String> locations = params.locations() == null || params.locations().isEmpty()
                ? snapshot.preferredLocations() : params.locations();
        Scope scope = SavedSearchService.parseScope(params.scope());
        boolean global = Boolean.TRUE.equals(params.includeGlobalRemote());
        boolean senior = Boolean.TRUE.equals(params.includeSeniorRoles());

        List<String> requiredSkills = snapshot.skills().stream().map(Skill::name).toList();
        Profile scoringProfile = withSearchLocation(snapshot, country, state, locations, params.remoteOk());
        // Digests always look back one day, whatever maxAgeDays the saved search was created with.
        SearchRequest request = new SearchRequest(country, scope, state, locations, 1, global, senior,
                snapshot.targetTitles(), requiredSkills, snapshot.totalExperienceMonths(), snapshot.isFresher(),
                false);

        List<Job> jobs = jobSearchService.search(request);
        Set<String> alreadySent = digestLogs.findJobIdsBySavedSearchId(search.getId());
        List<ScoredJob> fresh = scorer.rank(scoringProfile, jobs, now).stream()
                .filter(scored -> scored.score() >= props.minScore()
                        && !alreadySent.contains(scored.job().id()))
                .limit(10)
                .toList();

        if (!fresh.isEmpty()) {
            String unsubscribeUrl = props.appBaseUrl() + "/api/unsubscribe?token=" + tokens.createToken(search.getId());
            mailer.send(search, fresh, unsubscribeUrl);
            digestLogs.saveAll(fresh.stream()
                    .map(scored -> new DigestLog(search.getId(), scored.job().id(), now)).toList());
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

    // Same remote-location handling as SearchService.withSearchLocation (remoteOk adds/drops "Remote").
    private static Profile withSearchLocation(Profile profile, String country, String state,
            List<String> locations, Boolean remoteOk) {
        List<String> effective = new ArrayList<>(locations);
        boolean hasRemote = effective.stream().anyMatch(v -> v != null && v.equalsIgnoreCase("remote"));
        if (Boolean.TRUE.equals(remoteOk) && !hasRemote) {
            effective.add("Remote");
        } else if (Boolean.FALSE.equals(remoteOk)) {
            effective.removeIf(v -> v != null && v.equalsIgnoreCase("remote"));
        }
        return new Profile(profile.fullName(), profile.contact(), profile.headline(),
                profile.totalExperienceMonths(), profile.isFresher(), profile.targetTitles(), profile.skills(),
                profile.education(), profile.projects(), profile.workHistory(), country, state, effective,
                profile.searchKeywords());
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
