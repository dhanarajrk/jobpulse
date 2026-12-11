package com.jobpulse.matching;

import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ScoredJobDto;

/** Maps the internal scored job to the flat wire DTO (spec 11). */
public final class ScoredJobView {

    private ScoredJobView() {
    }

    public static ScoredJobDto from(ScoredJob scored) {
        JobDto job = scored.job();
        return new ScoredJobDto(job.id(), job.source(), job.title(), job.company(), job.location(),
                job.country(), job.state(), job.city(), job.remote(), job.employmentType(),
                job.experienceHint(), job.description(), job.applyUrl(), job.postedAt(), job.fetchedAt(),
                job.skillsDetected(), scored.score(), scored.matchedSkills(), scored.missingSkills(),
                scored.reasons());
    }
}
