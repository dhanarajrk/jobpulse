package com.jobpulse.matching;

import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ProfileDto;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/** Deterministic scoring contract; operates on wire DTOs so this service needs no other service's types. */
public interface Scorer {

    ScoredJob score(ProfileDto profile, JobDto job, Instant now);

    /** Highest score first, then newest job first. */
    default List<ScoredJob> rank(ProfileDto profile, List<JobDto> jobs, Instant now) {
        Comparator<ScoredJob> byScore = Comparator.comparingDouble(ScoredJob::score).reversed();
        Comparator<ScoredJob> byDate = Comparator.comparing(
                (ScoredJob scored) -> scored.job().postedAt(), Comparator.nullsLast(Comparator.<Instant>reverseOrder()));
        return jobs.stream()
                .map(job -> score(profile, job, now))
                .sorted(byScore.thenComparing(byDate))
                .toList();
    }
}
