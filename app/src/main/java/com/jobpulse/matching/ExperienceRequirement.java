package com.jobpulse.matching;

/** Minimum years a job asks for; fresher wording marks an entry-level-only role. */
public record ExperienceRequirement(boolean fresherOnly, int minYears) {
}
