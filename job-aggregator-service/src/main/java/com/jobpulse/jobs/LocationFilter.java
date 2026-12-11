package com.jobpulse.jobs;

import com.jobpulse.common.Scope;

/** Country-scoped filtering with optional state/city narrowing (spec 9.8). */
public final class LocationFilter {

    public boolean keep(Job job, SearchRequest request) {
        if (job.country() == null) {
            return job.remote() && request.includeGlobalRemote();
        }
        if (!job.country().equalsIgnoreCase(request.country())) {
            return request.includeGlobalRemote();
        }
        if (request.scope() == Scope.STATE) {
            return request.state() == null || request.state().equalsIgnoreCase(job.state());
        }
        if (request.scope() == Scope.CITY) {
            return request.locations().isEmpty() || request.locations().stream()
                    .anyMatch(location -> location.equalsIgnoreCase(job.city()));
        }
        return true;
    }
}
