package com.jobpulse.jobs;

import java.time.Instant;
import java.util.List;

/** A normalized job (spec 9.2). */
public record Job(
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

    public Job {
        skillsDetected = skillsDetected == null ? List.of() : List.copyOf(skillsDetected);
    }
}
