package com.jobpulse.jobs;

import java.time.Duration;
import java.time.Instant;

/** Drops jobs older than maxAgeDays (0 means any age); jobs without a date are kept and badged later. */
public final class FreshnessFilter {

    public boolean keep(Job job, Instant now, int maxAgeDays) {
        return maxAgeDays <= 0 || job.postedAt() == null
                || !job.postedAt().isBefore(now.minus(Duration.ofDays(maxAgeDays)));
    }
}
