package com.jobpulse.common.dto;

/** Internal tailor request (spec 14.5): profile is the PII-free llm projection, job description already truncated by caller. */
public record TailorRequestDto(TailorProfileDto profile, JobDto job, ScoreBreakdownDto scoreBreakdown) {
}
