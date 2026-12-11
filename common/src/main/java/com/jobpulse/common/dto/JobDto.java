package com.jobpulse.common.dto;

import java.time.Instant;
import java.util.List;

/** Wire mirror of job-aggregator's normalized Job (spec 9.2), used by matching-service. */
public record JobDto(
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
        List<String> skillsDetected) {

    public JobDto {
        skillsDetected = skillsDetected == null ? List.of() : List.copyOf(skillsDetected);
    }
}
