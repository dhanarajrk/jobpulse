package com.jobpulse.jobs;

import com.jobpulse.common.dto.ScoredJobDto;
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
        List<ScoredJobDto> jobs,
        List<String> sources) {

    public static final String RUNNING = "RUNNING";
    public static final String DONE = "DONE";

    public SearchState {
        locations = locations == null ? List.of() : List.copyOf(locations);
        jobs = jobs == null ? List.of() : List.copyOf(jobs);
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    /** Older callers without a source selection (empty sources = all sources). */
    public SearchState(UUID searchId, UUID ownerId, UUID profileId, String status, Instant startedAt,
            long durationMs, String country, String state, List<String> locations, String scope,
            int maxAgeDays, boolean remoteOk, boolean includeGlobalRemote, boolean includeSeniorRoles,
            boolean refresh, String keywords, List<ScoredJobDto> jobs) {
        this(searchId, ownerId, profileId, status, startedAt, durationMs, country, state, locations, scope,
                maxAgeDays, remoteOk, includeGlobalRemote, includeSeniorRoles, refresh, keywords, jobs,
                List.of());
    }

    public SearchState withJobs(List<ScoredJobDto> newJobs) {
        return new SearchState(searchId, ownerId, profileId, status, startedAt, durationMs, country, state,
                locations, scope, maxAgeDays, remoteOk, includeGlobalRemote, includeSeniorRoles, refresh,
                keywords, newJobs, sources);
    }

    public SearchState done(long elapsedMs) {
        return new SearchState(searchId, ownerId, profileId, DONE, startedAt, elapsedMs, country, state,
                locations, scope, maxAgeDays, remoteOk, includeGlobalRemote, includeSeniorRoles, refresh,
                keywords, jobs, sources);
    }
}
