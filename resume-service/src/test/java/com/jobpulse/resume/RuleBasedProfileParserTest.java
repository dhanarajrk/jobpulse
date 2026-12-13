package com.jobpulse.resume;

import com.jobpulse.common.Locations;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class RuleBasedProfileParserTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Locations locations = new Locations(objectMapper);
    private final RuleBasedProfileParser parser = new RuleBasedProfileParser(
            new SkillMatcher(new SkillCatalog(objectMapper)), locations, new TitleRules(objectMapper));
    private final ContactExtractor contactExtractor = new ContactExtractor(locations);
    private final PiiStripper piiStripper = new PiiStripper();

    @Test
    void parsesFresherFixture() throws IOException {
        Profile profile = parse(fixture("resumes/fresher-java.txt"));

        assertThat(profile.fullName()).isEqualTo("Priya Sharma");
        assertThat(profile.headline()).contains("Full Stack");
        assertThat(skill(profile, "Java").level()).isEqualTo("intermediate");
        assertThat(skill(profile, "Spring Boot").level()).isEqualTo("intermediate");
        assertThat(skill(profile, "MySQL").level()).isEqualTo("intermediate");
        assertThat(skill(profile, "JavaScript").level()).isEqualTo("beginner");
        assertThat(skill(profile, "SQL").level()).isEqualTo("beginner");
        assertThat(profile.skills()).noneMatch(skill -> skill.level().equals("advanced"));

        assertThat(profile.workHistory()).hasSize(2);
        assertThat(profile.workHistory().get(0).startDate()).isEqualTo("2024-11");
        assertThat(profile.workHistory().get(0).endDate()).isEqualTo("2025-04");
        assertThat(profile.workHistory().get(0).months()).isEqualTo(6);
        assertThat(profile.workHistory().get(0).bullets()).hasSize(2);
        assertThat(profile.workHistory().get(1).startDate()).isEqualTo("2023-10");
        assertThat(profile.workHistory().get(1).endDate()).isEqualTo("2023-11");
        assertThat(profile.workHistory().get(1).months()).isEqualTo(2);
        assertThat(profile.totalExperienceMonths()).isEqualTo(8);
        assertThat(profile.isFresher()).isTrue();

        assertThat(profile.projects()).hasSize(1);
        assertThat(profile.projects().get(0).name()).isEqualTo("E-Commerce Backend");
        assertThat(profile.projects().get(0).bullets()).hasSize(2);
        assertThat(profile.projects().get(0).techStack()).contains("Java", "Spring Boot", "MySQL");

        assertThat(profile.education()).isNotEmpty();
        assertThat(profile.education().get(0).degree()).contains("B.Tech");
        assertThat(profile.education().get(0).institution()).contains("PES University");
        assertThat(profile.education().get(0).startYear()).isEqualTo(2020);
        assertThat(profile.education().get(0).endYear()).isEqualTo(2024);

        assertThat(profile.targetTitles()).contains("Java Backend Developer", "Frontend Developer");
        assertThat(profile.country()).isEqualTo("IN");
        assertThat(profile.state()).isEqualTo("Karnataka");
        assertThat(profile.preferredLocations()).contains("Bengaluru", "Remote");
        assertThat(profile.searchKeywords()).contains("java", "spring boot");
    }

    @Test
    void contactIsExtractedFromRawTextAndExcludedFromLlmProjection() throws IOException {
        Profile profile = parse(fixture("resumes/fresher-java.txt"));

        assertThat(profile.contact().email()).isEqualTo("priya.sharma@example.com");
        assertThat(profile.contact().phone()).isNotBlank();
        assertThat(profile.contact().location()).contains("Bengaluru");
        assertThat(profile.contact().links()).extracting(Link::label).contains("GitHub", "LinkedIn");

        assertThat(profile.llm().contact()).isNull();
        assertThat(profile.full().contact().email()).isEqualTo("priya.sharma@example.com");
        assertThat(profile.llm().skills()).isEqualTo(profile.skills());
    }

    @Test
    void sumsMonthRangesIncludingSharedYearRanges() {
        Profile profile = parse("""
                Skills
                Java

                Experience
                Software Engineer
                Acme
                Nov 2024 - Apr 2025
                - Built APIs

                Intern
                Beta
                Oct-Nov 2023
                - Wrote tests
                """);

        assertThat(profile.workHistory()).extracting(WorkHistory::months).containsExactly(6, 2);
        assertThat(profile.totalExperienceMonths()).isEqualTo(8);
        assertThat(profile.isFresher()).isTrue();
    }

    @Test
    void isFresherBoundaryIsTwelveMonths() {
        Profile elevenMonths = parse(experience("Jan 2024 - Nov 2024"));
        Profile twelveMonths = parse(experience("Jan 2024 - Dec 2024"));

        assertThat(elevenMonths.totalExperienceMonths()).isEqualTo(11);
        assertThat(elevenMonths.isFresher()).isTrue();
        assertThat(twelveMonths.totalExperienceMonths()).isEqualTo(12);
        assertThat(twelveMonths.isFresher()).isFalse();
    }

    @Test
    void parsesExperiencedFixtureWithPresentJob() throws IOException {
        Profile profile = parse(fixture("resumes/backend-two-years.txt"));

        assertThat(profile.fullName()).isEqualTo("Rahul Verma");
        assertThat(profile.isFresher()).isFalse();
        assertThat(profile.totalExperienceMonths()).isGreaterThanOrEqualTo(12);
        assertThat(profile.workHistory().get(0).endDate()).isEqualTo("present");
        assertThat(profile.state()).isEqualTo("Maharashtra");
        assertThat(profile.country()).isEqualTo("IN");
        assertThat(skill(profile, "Java").level()).isEqualTo("intermediate");
        assertThat(profile.skills()).noneMatch(skill -> skill.level().equals("advanced"));
    }

    @Test
    void isDeterministic() throws IOException {
        String raw = fixture("resumes/fresher-java.txt");

        assertThat(parse(raw)).isEqualTo(parse(raw));
    }

    @Test
    void joinsWrappedProjectLinesAndParsesTrainingAsExperience() {
        Profile profile = parse("""
                Skills
                Java, Redis

                Projects
                ShopKart - Checkout platform
                - Built checkout service that validates carts and records
                answers, with Redis rate limiting and retries on failure
                - Integrated payments for daily orders

                Training and Experience
                Java Intern, Acme
                Jan 2024 - Jun 2024
                - Shadowed senior engineers

                Education
                B.E. in Computer Science, State University of Mysuru Graduated 2024
                """);

        assertThat(profile.projects()).hasSize(1);
        assertThat(profile.projects().get(0).bullets()).hasSize(2);
        assertThat(profile.projects().get(0).bullets().get(0)).endsWith("on failure");
        assertThat(profile.workHistory()).isNotEmpty();
        assertThat(profile.education().get(0).degree()).isEqualTo("B.E. in Computer Science");
        assertThat(profile.education().get(0).institution()).contains("State University");
        assertThat(profile.education().get(0).endYear()).isEqualTo(2024);
    }

    private Profile parse(String raw) {
        return parser.parse(piiStripper.strip(raw), contactExtractor.extract(raw));
    }

    private static Skill skill(Profile profile, String name) {
        return profile.skills().stream()
                .filter(skill -> skill.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing skill " + name));
    }

    private static String experience(String range) {
        return "Experience\nSoftware Engineer\nAcme\n" + range + "\n- Built APIs";
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = RuleBasedProfileParserTest.class.getResourceAsStream("/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
