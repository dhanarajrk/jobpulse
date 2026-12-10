package com.jobpulse.matching;

import com.jobpulse.jobs.Job;
import java.time.Instant;
import java.util.List;

/** Flat JSON shape of a scored job (spec 11): the normalized job plus score fields. */
public record ScoredJobView(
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

    public static ScoredJobView from(ScoredJob scored) {
        Job job = scored.job();
        return new ScoredJobView(job.id(), job.source(), job.title(), job.company(), job.location(),
                job.country(), job.state(), job.city(), job.remote(), job.employmentType(),
                job.experienceHint(), job.description(), job.applyUrl(), job.postedAt(), job.fetchedAt(),
                job.skillsDetected(), scored.score(), scored.matchedSkills(), scored.missingSkills(),
                scored.reasons());
    }
}
