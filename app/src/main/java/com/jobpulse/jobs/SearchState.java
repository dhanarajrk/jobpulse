package com.jobpulse.jobs;

import com.jobpulse.matching.ScoredJobView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Search state kept in Redis for 1 hour (spec 9.7); jobs carry full descriptions for Phase 2. */
public record SearchState(
        UUID searchId,
        UUID ownerId,
        UUID profileId,
        String status,
        Instant startedAt,
        long durationMs,
        String country,
        String state,
        List<String> locations,
        String scope,
        int maxAgeDays,
        boolean remoteOk,
        boolean includeGlobalRemote,
        boolean includeSeniorRoles,
        boolean refresh,
        String keywords,
        List<ScoredJobView> jobs) {

    public static final String RUNNING = "RUNNING";
    public static final String DONE = "DONE";

    public SearchState {
        locations = locations == null ? List.of() : List.copyOf(locations);
        jobs = jobs == null ? List.of() : List.copyOf(jobs);
    }

    public SearchState withJobs(List<ScoredJobView> newJobs) {
        return new SearchState(searchId, ownerId, profileId, status, startedAt, durationMs, country, state,
                locations, scope, maxAgeDays, remoteOk, includeGlobalRemote, includeSeniorRoles, refresh,
                keywords, newJobs);
    }

    public SearchState done(long elapsedMs) {
        return new SearchState(searchId, ownerId, profileId, DONE, startedAt, elapsedMs, country, state,
                locations, scope, maxAgeDays, remoteOk, includeGlobalRemote, includeSeniorRoles, refresh,
                keywords, jobs);
    }
}
