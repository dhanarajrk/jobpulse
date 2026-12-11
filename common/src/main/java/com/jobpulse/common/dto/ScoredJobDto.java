package com.jobpulse.common.dto;

import java.time.Instant;
import java.util.List;

/** Flat scored-job JSON shape (spec 11): the normalized job plus score fields. Same fields as the old ScoredJobView. */
public record ScoredJobDto(
        String id,
        String source,
        String title,
        String company,
        String location,
        String country,
        String state,
        String city,
        boolean remote,
        String employmentType,
        String experienceHint,
        String description,
        String applyUrl,
        Instant postedAt,
        Instant fetchedAt,
        List<String> skillsDetected,
        double score,
        List<String> matchedSkills,
        List<String> missingSkills,
        List<String> reasons) {

    public ScoredJobDto {
        matchedSkills = matchedSkills == null ? List.of() : List.copyOf(matchedSkills);
        missingSkills = missingSkills == null ? List.of() : List.copyOf(missingSkills);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }
}
