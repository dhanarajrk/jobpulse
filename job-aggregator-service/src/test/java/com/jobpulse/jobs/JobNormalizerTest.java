package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.Locations;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JobNormalizerTest {

    private JobNormalizer normalizer;

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper();
        normalizer = new JobNormalizer(new SkillMatcher(new SkillCatalog(mapper)),
                new LocationResolver(new Locations(mapper)));
    }

    private Job normalize(String description) {
        RawJob raw = new RawJob("greenhouse", "1", "Software Engineer", "Acme", "Bengaluru, India",
                false, null, "https://example.com/jobs/1", description, null, null);
        return normalizer.normalize(raw, "IN");
    }

    @Test
    void parsesRangeMinimumFromDescription() {
        assertThat(normalize("We are looking for 4-6 years of experience in Java.").experienceHint())
                .isEqualTo("4");
    }

    @Test
    void zeroStartRangeMeansFreshersWelcome() {
        assertThat(normalize("Candidates with 0-4 years of experience may apply.").experienceHint())
                .isEqualTo("0");
    }

    @Test
    void parsesPlusYearsInExperienceContext() {
        assertThat(normalize("Required experience: 5+ years in Java and Spring.").experienceHint())
                .isEqualTo("5");
    }

    @Test
    void ignoresYearsWithoutExperienceContext() {
        assertThat(normalize("Founded 20+ years ago, our platform excels at scale.").experienceHint())
                .isNull();
    }

    @Test
    void fresherGateDropsJobsRequiring4PlusYears() {
        Job senior = normalize("4-6 years of experience with Java Spring");
        Job entry = normalize("0-4 years of experience with Java Spring");
        RelevanceFilter filter = new RelevanceFilter();

        assertThat(filter.keep(senior, fresherRequest(false))).isFalse();
        assertThat(filter.keep(entry, fresherRequest(false))).isTrue();
        // Opting into senior roles lifts the experience gate.
        assertThat(filter.keep(senior, fresherRequest(true))).isTrue();
    }

    @Test
    void seniorTitleWithoutExplicitYearsGetsSeniorityHint() {
        assertThat(JobNormalizer.experienceHint("Senior Java Developer", "")).isEqualTo("4");
        assertThat(JobNormalizer.experienceHint("Lead Backend Engineer", "")).isEqualTo("6");
        assertThat(JobNormalizer.experienceHint("Engineering Manager", "")).isEqualTo("6");
        assertThat(JobNormalizer.experienceHint("Software Engineer", "")).isNull();
        // Explicit years still win over seniority words.
        assertThat(JobNormalizer.experienceHint("Senior Developer, 2+ years experience", "")).isEqualTo("2");
    }

    @Test
    void zeroMonthsDropsSeniorTitleAndOneYearJobs() {
        RelevanceFilter filter = new RelevanceFilter();
        Job seniorTitle = normalizer.normalize(new RawJob("greenhouse", "2", "Senior Java Developer",
                "Acme", "Bengaluru, India", false, null, "https://example.com/jobs/2",
                "Java Spring Boot opening, great team", null, null), "IN");
        Job oneYear = normalize("1+ years of experience with Java Spring");
        Job fresher = normalize("0-1 years of experience with Java Spring");

        assertThat(seniorTitle.experienceHint()).isEqualTo("4");
        assertThat(filter.keep(seniorTitle, request(0, false))).isFalse();
        assertThat(filter.keep(seniorTitle, request(0, true))).isTrue();
        assertThat(filter.keep(oneYear, request(0, false))).isFalse();
        assertThat(filter.keep(oneYear, request(7, false))).isTrue();
        assertThat(filter.keep(fresher, request(0, false))).isTrue();
    }

    private static SearchRequest request(int months, boolean includeSeniorRoles) {
        return new SearchRequest("IN", null, null, null, 7, false, includeSeniorRoles,
                List.of("Software Engineer"), List.of("Java", "Spring Boot"), months, true);
    }

    private static SearchRequest fresherRequest(boolean includeSeniorRoles) {
        return new SearchRequest("IN", null, null, null, 7, false, includeSeniorRoles,
                List.of("Software Engineer"), List.of("Java", "Spring"), 7, true);
    }
}
