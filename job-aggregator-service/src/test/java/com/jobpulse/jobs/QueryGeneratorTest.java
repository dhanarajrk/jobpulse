package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class QueryGeneratorTest {

    private final QueryGenerator generator = new QueryGenerator();

    private static SearchRequest request(boolean fresher, List<String> skills) {
        return new SearchRequest("IN", null, null, null, 7, false, false,
                List.of("Software Engineer"), skills, fresher ? 0 : 36, fresher);
    }

    @Test
    void experiencedUsesGenericTitlesAndCapsAtEight() {
        List<String> queries = generator.generate(request(false, List.of("Java", "Spring Boot", "Microservices")));

        assertThat(queries).hasSize(8);
        assertThat(queries).contains("Software Engineer Java", "Java Spring Boot developer",
                "Software Engineer", "Software Developer");
        assertThat(queries).doesNotContain("Software Engineer fresher",
                "Associate Software Engineer", "Graduate Engineer Trainee");
    }

    @Test
    void fresherAddsFresherQueriesAndTitles() {
        List<String> queries = generator.generate(request(true, List.of("Java", "Spring Boot")));

        assertThat(queries).hasSize(8);
        assertThat(queries).contains("Software Engineer Java", "Software Engineer fresher",
                "Java Spring Boot developer", "Associate Software Engineer", "Graduate Engineer Trainee");
    }

    @Test
    void oneSkillSkipsTheSkillPairQuery() {
        List<String> few = generator.generate(request(false, List.of("Java")));
        List<String> many = generator.generate(request(false, List.of("Java", "Spring Boot", "Microservices")));

        assertThat(few).hasSize(8).doesNotContain("Java Spring Boot developer").contains("Java developer");
        assertThat(many).hasSize(8).contains("Java Spring Boot developer");
    }

    @Test
    void fresherRotatesSenioritySynonymsAcrossPrimaryAndAdjacentTitles() {
        SearchRequest request = new SearchRequest("IN", null, null, null, 7, false, false,
                List.of("Full Stack Developer", "Frontend Developer", "React Developer", "Backend Developer"),
                List.of("React", "Node.js", "TypeScript"), 0, true);

        // Plain titles outrank seniority phrasing (live JSearch: plain returns full pages,
        // "junior/entry level ..." returns ~0), so only the first rotations fit in the cap.
        assertThat(generator.generate(request))
                .contains("junior Full Stack Developer", "entry level Frontend Developer",
                        "React Node.js developer", "Frontend Developer", "Backend Developer");
    }

    @Test
    void nonSoftwareTitleSkipsGenericSoftwareQueries() {
        SearchRequest request = new SearchRequest("IN", null, null, null, 7, false, false,
                List.of("HR Executive"), List.of("Communication", "Leadership"), 24, false);

        List<String> queries = generator.generate(request);

        assertThat(queries).contains("HR Executive");
        assertThat(queries).noneMatch(query -> query.toLowerCase().contains("software engineer"));
    }

    @Test
    void electricalTitlesSkipGenericSoftwareQueries() {
        SearchRequest request = new SearchRequest("IN", null, null, null, 7, false, false,
                List.of("Electrical Engineer", "Embedded Systems Engineer"),
                List.of("AutoCAD", "MATLAB", "PLC"), 36, false);

        List<String> queries = generator.generate(request);

        assertThat(queries).contains("Electrical Engineer", "Embedded Systems Engineer", "AutoCAD MATLAB");
        assertThat(queries).doesNotContain("AutoCAD MATLAB developer", "Software Engineer AutoCAD");
        assertThat(queries).noneMatch(query -> query.toLowerCase().contains("software engineer"));
    }

    @Test
    void experiencedCandidateGetsNoJuniorSynonyms() {
        SearchRequest request = new SearchRequest("IN", null, null, null, 7, false, false,
                List.of("Frontend Developer", "Backend Developer"),
                List.of("React", "Node.js"), 60, false);

        assertThat(generator.generate(request))
                .doesNotContain("junior Frontend Developer", "fresher Backend Developer");
    }
}
