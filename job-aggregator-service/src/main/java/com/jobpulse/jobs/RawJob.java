package com.jobpulse.jobs;

import java.time.Instant;

/** A raw job as returned by a source, before normalization. */
public record RawJob(
        String source,
        String sourceJobId,
        String title,
        String company,
        String location,
        boolean remote,
        Instant postedAt,
        String applyUrl,
        String description,
        String employmentType,
        String experienceHint) {
}
