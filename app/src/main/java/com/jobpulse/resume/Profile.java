package com.jobpulse.resume;

import java.util.List;

/**
 * The parsed candidate profile (section 7.1). {@link #llm()} is the projection sent to
 * providers and contains no contact data; {@link #full()} is stored and shown to the user.
 */
public record Profile(
        String fullName,
        Contact contact,
        String headline,
        int totalExperienceMonths,
        boolean isFresher,
        List<String> targetTitles,
        List<Skill> skills,
        List<Education> education,
        List<ProjectEntry> projects,
        List<WorkHistory> workHistory,
        String country,
        String state,
        List<String> preferredLocations,
        List<String> searchKeywords) {

    public Profile {
        targetTitles = copy(targetTitles);
        skills = copy(skills);
        education = copy(education);
        projects = copy(projects);
        workHistory = copy(workHistory);
        preferredLocations = copy(preferredLocations);
        searchKeywords = copy(searchKeywords);
    }

    /** Projection for any AI provider: identical minus the contact block. */
    public Profile llm() {
        return new Profile(fullName, null, headline, totalExperienceMonths, isFresher, targetTitles, skills,
                education, projects, workHistory, country, state, preferredLocations, searchKeywords);
    }

    public Profile full() {
        return this;
    }

    private static <T> List<T> copy(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }
}
