package com.jobpulse.matching;

import com.jobpulse.jobs.Job;
import com.jobpulse.resume.Profile;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/** Deterministic scoring contract; Phase 2 reuses the returned breakdown. */
public interface Scorer {

    ScoredJob score(Profile profile, Job job, Instant now);

    /** Highest score first, then newest job first. */
    default List<ScoredJob> rank(Profile profile, List<Job> jobs, Instant now) {
        Comparator<ScoredJob> byScore = Comparator.comparingDouble(ScoredJob::score).reversed();
        Comparator<ScoredJob> byDate = Comparator.comparing(
                (ScoredJob scored) -> scored.job().postedAt(), Comparator.nullsLast(Comparator.<Instant>reverseOrder()));
        return jobs.stream()
                .map(job -> score(profile, job, now))
                .sorted(byScore.thenComparing(byDate))
                .toList();
    }
}
