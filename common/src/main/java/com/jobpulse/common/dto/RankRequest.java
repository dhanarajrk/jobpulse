package com.jobpulse.common.dto;

import java.time.Instant;
import java.util.List;

/** POST /internal/scoring/rank body: score these jobs for this profile as of {@code now}. */
public record RankRequest(ProfileDto profile, List<JobDto> jobs, Instant now) {
}
