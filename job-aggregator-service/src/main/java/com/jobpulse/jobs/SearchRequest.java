package com.jobpulse.jobs;

import com.jobpulse.common.Scope;
import java.util.List;

/** Search parameters; compact constructor applies the spec defaults. */
public record SearchRequest(
        String country,
        Scope scope,
        String state,
        List<String> locations,
        int maxAgeDays,
        boolean includeGlobalRemote,
        boolean includeSeniorRoles,
        List<String> targetTitles,
        List<String> requiredSkills,
        int totalExperienceMonths,
        boolean isFresher,
        boolean refresh,
        List<String> sources) {

    public SearchRequest(String country, Scope scope, String state, List<String> locations, int maxAgeDays,
            boolean includeGlobalRemote, boolean includeSeniorRoles, List<String> targetTitles,
            List<String> requiredSkills, int totalExperienceMonths, boolean isFresher) {
        this(country, scope, state, locations, maxAgeDays, includeGlobalRemote, includeSeniorRoles,
                targetTitles, requiredSkills, totalExperienceMonths, isFresher, false, List.of());
    }

    public SearchRequest {
        if (country == null || country.isBlank()) {
            country = "IN";
        }
        if (scope == null) {
            scope = Scope.COUNTRY;
        }
        if (maxAgeDays <= 0) {
            maxAgeDays = 7;
        }
        if (locations == null) {
            locations = List.of();
        }
        if (targetTitles == null) {
            targetTitles = List.of();
        }
        if (requiredSkills == null) {
            requiredSkills = List.of();
        }
        if (totalExperienceMonths < 0) {
            totalExperienceMonths = 0;
        }
        sources = sources == null ? List.of() : List.copyOf(sources);
    }
}
