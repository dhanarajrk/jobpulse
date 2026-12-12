package com.jobpulse.common.dto;

import java.util.List;

/** Deterministic score parts forwarded to the tailor agent (spec 14.5). Components may be 0 when only total is known. */
public record ScoreBreakdownDto(double score, double skill, double title, double experience, double location,
        double freshness, List<String> matched, List<String> missing) {
    public ScoreBreakdownDto {
        matched = matched == null ? List.of() : List.copyOf(matched);
        missing = missing == null ? List.of() : List.copyOf(missing);
    }
}
