package com.jobpulse.jobs;

import com.jobpulse.common.dto.ScoredJobDto;
import java.util.List;
import java.util.UUID;

/** Everything known about a search so far, plus the form values that started it (for Refresh). */
public record SearchResults(
        UUID searchId,
        UUID profileId,
        String status,
        long durationMs,
        String country,
        String state,
        List<String> locations,
        String scope,
        int maxAgeDays,
        boolean remoteOk,
        boolean includeGlobalRemote,
        boolean includeSeniorRoles,
        List<ScoredJobDto> jobs,
        List<String> sources) {

    public static SearchResults from(SearchState state) {
        return new SearchResults(state.searchId(), state.profileId(), state.status(), state.durationMs(),
                state.country(), state.state(), state.locations(), state.scope(), state.maxAgeDays(),
                state.remoteOk(), state.includeGlobalRemote(), state.includeSeniorRoles(), state.jobs(),
                state.sources());
    }
}
