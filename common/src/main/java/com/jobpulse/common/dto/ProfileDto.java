package com.jobpulse.common.dto;

import java.util.List;

/**
 * The profile projection other services need for searching and scoring (spec 11/21).
 * Deliberately has no contact block, education, projects or work history: those never
 * leave resume-service.
 */
public record ProfileDto(
        String fullName,
        int totalExperienceMonths,
        boolean isFresher,
        List<String> targetTitles,
        List<SkillDto> skills,
        String country,
        String state,
        List<String> preferredLocations,
        List<String> searchKeywords) {

    public ProfileDto {
        targetTitles = targetTitles == null ? List.of() : List.copyOf(targetTitles);
        skills = skills == null ? List.of() : List.copyOf(skills);
        preferredLocations = preferredLocations == null ? List.of() : List.copyOf(preferredLocations);
        searchKeywords = searchKeywords == null ? List.of() : List.copyOf(searchKeywords);
    }

    public ProfileDto withLocation(String country, String state, List<String> locations) {
        return new ProfileDto(fullName, totalExperienceMonths, isFresher, targetTitles, skills,
                country, state, locations, searchKeywords);
    }
}
