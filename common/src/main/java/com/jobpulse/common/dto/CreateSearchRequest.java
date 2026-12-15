package com.jobpulse.common.dto;

import java.util.List;
import java.util.UUID;

/** POST /api/searches body (spec 11); nulls mean "use the profile default". */
public record CreateSearchRequest(
        UUID profileId,
        Integer maxAgeDays,
        String country,
        String state,
        List<String> locations,
        String scope,
        Boolean remoteOk,
        Boolean includeGlobalRemote,
        Boolean includeSeniorRoles,
        Boolean refresh,
        List<String> sources) {

    /** Older callers without a source selection (null/empty sources = all sources). */
    public CreateSearchRequest(UUID profileId, Integer maxAgeDays, String country, String state,
            List<String> locations, String scope, Boolean remoteOk, Boolean includeGlobalRemote,
            Boolean includeSeniorRoles, Boolean refresh) {
        this(profileId, maxAgeDays, country, state, locations, scope, remoteOk, includeGlobalRemote,
                includeSeniorRoles, refresh, null);
    }
}
