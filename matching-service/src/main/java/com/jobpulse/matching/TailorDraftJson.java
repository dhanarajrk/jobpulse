package com.jobpulse.matching;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** Model output shape parsed by the agent. Verdict/percent/keywords from the model are ignored; code recomputes them. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TailorDraftJson(Double rating, List<String> strengths, List<String> gaps, DraftResume resume) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DraftResume(String headline, String summary, List<DraftSkillGroup> skills,
            List<DraftExperience> experience, List<DraftProject> projects, List<DraftEducation> education) {
        public DraftResume {
            skills = skills == null ? List.of() : List.copyOf(skills);
            experience = experience == null ? List.of() : List.copyOf(experience);
            projects = projects == null ? List.of() : List.copyOf(projects);
            education = education == null ? List.of() : List.copyOf(education);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DraftSkillGroup(String group, List<String> items) {
        public DraftSkillGroup {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DraftExperience(String title, String company, String start, String end, List<String> bullets) {
        public DraftExperience {
            bullets = bullets == null ? List.of() : List.copyOf(bullets);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DraftProject(String name, List<String> techStack, List<String> bullets, String dates,
            List<String> links) {
        public DraftProject {
            techStack = techStack == null ? List.of() : List.copyOf(techStack);
            bullets = bullets == null ? List.of() : List.copyOf(bullets);
            dates = dates == null ? "" : dates;
            links = links == null ? List.of() : List.copyOf(links);
        }

        public DraftProject(String name, List<String> techStack, List<String> bullets) {
            this(name, techStack, bullets, "", List.of());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DraftEducation(String degree, String institution, Integer startYear, Integer endYear) {
    }
}
