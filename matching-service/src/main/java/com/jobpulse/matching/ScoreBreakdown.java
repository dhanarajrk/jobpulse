package com.jobpulse.matching;

import java.util.List;

/** Structured explanation of a score, kept for the Phase 2 tailor agent. */
public record ScoreBreakdown(ScoreComponents components, List<String> matched, List<String> missing) {

    public ScoreBreakdown {
        matched = matched == null ? List.of() : List.copyOf(matched);
        missing = missing == null ? List.of() : List.copyOf(missing);
    }
}
