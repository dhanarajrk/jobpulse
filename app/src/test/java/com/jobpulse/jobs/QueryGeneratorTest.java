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

        assertThat(few).hasSize(7).doesNotContain("Java Spring Boot developer");
        assertThat(many).hasSize(8).contains("Java Spring Boot developer");
    }
}
