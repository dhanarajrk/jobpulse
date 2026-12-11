package com.jobpulse.common.dto;

import java.util.List;

/** POST /internal/searches/run body (notification digest): run one fresh search for this profile snapshot. */
public record InternalSearchRequest(
        ProfileDto profile,
        String country,
        String state,
        List<String> locations,
        String scope,
        Boolean remoteOk,
        Boolean includeGlobalRemote,
        Boolean includeSeniorRoles) {
}
