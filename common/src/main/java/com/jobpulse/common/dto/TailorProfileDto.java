package com.jobpulse.common.dto;

import java.util.List;

/** PII-free profile projection for tailoring (spec 14): mirrors resume Profile minus contact; no contact field by construction. */
public record TailorProfileDto(
        String fullName,
        String headline,
        int totalExperienceMonths,
        boolean isFresher,
        List<String> targetTitles,
        List<SkillDto> skills,
        List<Education> education,
        List<ProjectEntry> projects,
        List<WorkHistory> workHistory,
        String country,
        String state,
        List<String> preferredLocations,
        List<String> searchKeywords) {

    public TailorProfileDto {
        targetTitles = targetTitles == null ? List.of() : List.copyOf(targetTitles);
        skills = skills == null ? List.of() : List.copyOf(skills);
        education = education == null ? List.of() : List.copyOf(education);
        projects = projects == null ? List.of() : List.copyOf(projects);
        workHistory = workHistory == null ? List.of() : List.copyOf(workHistory);
        preferredLocations = preferredLocations == null ? List.of() : List.copyOf(preferredLocations);
        searchKeywords = searchKeywords == null ? List.of() : List.copyOf(searchKeywords);
    }

    public record Education(String degree, String institution, Integer startYear, Integer endYear) {
    }

    public record ProjectEntry(String name, List<String> techStack, String summary, List<String> bullets,
            String dates, List<String> links) {
        public ProjectEntry {
            techStack = techStack == null ? List.of() : List.copyOf(techStack);
            bullets = bullets == null ? List.of() : List.copyOf(bullets);
            dates = dates == null ? "" : dates;
            links = links == null ? List.of() : List.copyOf(links);
        }

        public ProjectEntry(String name, List<String> techStack, String summary, List<String> bullets) {
            this(name, techStack, summary, bullets, "", List.of());
        }
    }

    public record WorkHistory(String title, String company, String startDate, String endDate, int months,
            List<String> bullets) {
        public WorkHistory {
            bullets = bullets == null ? List.of() : List.copyOf(bullets);
        }
    }
}
