package com.jobpulse.notify;

import java.util.UUID;

/** Snapshot of the job at "Mark applied" time; profileId is the resume it was applied with. */
public record CreateJobApplicationRequest(
        String jobId,
        String title,
        String company,
        String location,
        String applyUrl,
        String source,
        UUID profileId) {
}
