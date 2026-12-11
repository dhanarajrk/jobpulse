package com.jobpulse.common.dto;

/** Skill as sent between services; the slim view of resume's Skill, with no validation. */
public record SkillDto(String name, String category, String level, String evidence) {
}
