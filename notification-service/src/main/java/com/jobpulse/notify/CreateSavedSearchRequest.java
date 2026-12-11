package com.jobpulse.notify;

import java.util.List;
import java.util.UUID;

/** Mirrors the POST /searches form fields; every field except profileId/name is nullable (= profile default). */
public record CreateSavedSearchRequest(
        String name,
        UUID profileId,
        Integer maxAgeDays,
        String country,
        String state,
        List<String> locations,
        String scope,
        Boolean remoteOk,
        Boolean includeGlobalRemote,
        Boolean includeSeniorRoles,
        Boolean digestEnabled) {
}
