package com.jobpulse.matching;

import com.jobpulse.common.dto.JobDto;
import java.util.List;

/** A normalized job plus its deterministic score and explanation. */
public record ScoredJob(JobDto job, double score, ScoreBreakdown breakdown, List<String> reasons) {

    public ScoredJob {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }

    public List<String> matchedSkills() {
        return breakdown.matched();
    }

    public List<String> missingSkills() {
        return breakdown.missing();
    }
}
