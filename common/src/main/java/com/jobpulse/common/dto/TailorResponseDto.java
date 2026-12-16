package com.jobpulse.common.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** Tailored resume response (spec 14.6). Name/contact are added only at render time (C2), never here. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TailorResponseDto(
        String tailorId,
        double rating,
        String verdict,
        List<String> strengths,
        List<String> gaps,
        int atsMatchPercent,
        int beforeAtsMatchPercent,
        Keywords keywords,
        Resume resume,
        List<MetricSuggestion> metricSuggestions,
        List<ToolTrace> toolTrace,
        String mode,
        String model) {

    public TailorResponseDto {
        strengths = strengths == null ? List.of() : List.copyOf(strengths);
        gaps = gaps == null ? List.of() : List.copyOf(gaps);
        keywords = keywords == null ? new Keywords(List.of(), List.of(), List.of()) : keywords;
        resume = resume == null ? new Resume("", "", List.of(), List.of(), List.of(), List.of()) : resume;
        metricSuggestions = metricSuggestions == null ? List.of() : List.copyOf(metricSuggestions);
        toolTrace = toolTrace == null ? List.of() : List.copyOf(toolTrace);
        mode = mode == null ? "deterministic_fallback" : mode;
        model = model == null || model.isBlank() ? null : model.strip();
    }

    /** Pre-model callers: unknown model and no measured before percent (0), shown as absent in the UI. */
    public TailorResponseDto(String tailorId, double rating, String verdict, List<String> strengths,
            List<String> gaps, int atsMatchPercent, Keywords keywords, Resume resume,
            List<MetricSuggestion> metricSuggestions, List<ToolTrace> toolTrace, String mode) {
        this(tailorId, rating, verdict, strengths, gaps, atsMatchPercent, 0, keywords, resume,
                metricSuggestions, toolTrace, mode, null);
    }

    public TailorResponseDto withResume(Resume newResume) {
        return new TailorResponseDto(tailorId, rating, verdict, strengths, gaps, atsMatchPercent,
                beforeAtsMatchPercent, keywords, newResume, metricSuggestions, toolTrace, mode, model);
    }

    public record Keywords(List<String> covered, List<String> addable, List<String> notInProfile) {
        public Keywords {
            covered = covered == null ? List.of() : List.copyOf(covered);
            addable = addable == null ? List.of() : List.copyOf(addable);
            notInProfile = notInProfile == null ? List.of() : List.copyOf(notInProfile);
        }
    }

    public record Resume(String headline, String summary, List<SkillGroup> skills,
            List<Experience> experience, List<Project> projects, List<Education> education) {
        public Resume {
            skills = skills == null ? List.of() : List.copyOf(skills);
            experience = experience == null ? List.of() : List.copyOf(experience);
            projects = projects == null ? List.of() : List.copyOf(projects);
            education = education == null ? List.of() : List.copyOf(education);
        }
    }

    public record SkillGroup(String group, List<String> items) {
        public SkillGroup {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    public record Experience(String title, String company, String start, String end, List<String> bullets) {
        public Experience {
            bullets = bullets == null ? List.of() : List.copyOf(bullets);
        }
    }

    public record Project(String name, List<String> techStack, List<String> bullets, String dates,
            List<String> links) {
        public Project {
            techStack = techStack == null ? List.of() : List.copyOf(techStack);
            bullets = bullets == null ? List.of() : List.copyOf(bullets);
            dates = dates == null ? "" : dates;
            links = links == null ? List.of() : List.copyOf(links);
        }

        public Project(String name, List<String> techStack, List<String> bullets) {
            this(name, techStack, bullets, "", List.of());
        }
    }

    public record Education(String degree, String institution, Integer startYear, Integer endYear) {
    }

    public record MetricSuggestion(String section, String entry, String bullet, String prompt) {
    }

    public record ToolTrace(String tool, String summary) {
    }
}
