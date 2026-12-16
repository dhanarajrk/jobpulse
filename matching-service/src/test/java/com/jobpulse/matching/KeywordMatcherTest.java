package com.jobpulse.matching;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ScoreBreakdownDto;
import com.jobpulse.common.dto.SkillDto;
import com.jobpulse.common.dto.TailorProfileDto;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Golden keyword coverage (spec 14.4): covered / addable / notInProfile, extractor caps and stopwords. */
class KeywordMatcherTest {

    private final SkillCatalog catalog = new SkillCatalog(new JsonMapper());
    private final SkillMatcher skillMatcher = new SkillMatcher(catalog);
    private final KeywordMatcher matcher = new KeywordMatcher(catalog);
    private final KeywordExtractor extractor = new KeywordExtractor(skillMatcher);
    private final TailorPostProcessor postProcessor = new TailorPostProcessor(skillMatcher, catalog, matcher);

    static TailorProfileDto profile() {
        return new TailorProfileDto("Test User", "Java Developer", 24, false, List.of("Java Developer"),
                List.of(new SkillDto("Java", "language", "advanced", "Built Java APIs"),
                        new SkillDto("Spring Boot", "framework", "intermediate", "Spring Boot services")),
                List.of(new TailorProfileDto.Education("B.Tech", "State University", 2018, 2022)),
                List.of(new TailorProfileDto.ProjectEntry("Shop", List.of("Java"), "Shop service",
                        List.of("Built shop service"))),
                List.of(new TailorProfileDto.WorkHistory("Software Engineer", "Acme", "2022-01", "2024-01", 24,
                        List.of("Built Java API serving 5000 users"))),
                "IN", "Karnataka", List.of("Bengaluru"), List.of("Java"));
    }

    static JobDto job(String description) {
        return new JobDto("j1", "greenhouse", "Java Developer", "Acme", "Bengaluru", "IN", "Karnataka", "Bengaluru",
                false, "full-time", "2 years", description, "https://example.com/apply", Instant.now(), Instant.now(),
                List.of());
    }

    @Test
    void extractorFindsSkillsTitleAndRepeatedTermsWithoutStopwords() {
        List<String> keywords = extractor.extract(job(
                "Java and Spring Boot role. Java microservices. Microservices with Kubernetes. The team and the job."));
        assertTrue(keywords.contains("Java"), keywords.toString());
        assertTrue(keywords.contains("Spring Boot"), keywords.toString());
        assertTrue(keywords.contains("Java Developer"), keywords.toString());
        assertTrue(keywords.stream().anyMatch(k -> k.equalsIgnoreCase("microservices")), keywords.toString());
        assertFalse(keywords.stream().anyMatch(k -> k.equalsIgnoreCase("the")), keywords.toString());
        assertTrue(keywords.size() <= 25);
    }

    @Test
    void goldenCoveredAddableNotInProfileSplit() {
        KeywordMatcher.Result result = matcher.match("Java services",
                List.of("Java", "Spring Boot", "Kubernetes", "RabbitMQ"), profile());
        assertEquals(List.of("Java"), result.covered());
        assertEquals(List.of("Spring Boot"), result.addable());
        assertEquals(List.of("Kubernetes", "RabbitMQ"), result.notInProfile());
        assertEquals(25, result.atsMatchPercent());
    }

    @Test
    void beforePercentCountsKeywordsAlreadyInOriginalProfile() {
        // Java + Spring Boot are in the profile text, Kubernetes is not: 2 of 3, same denominator as "after".
        assertEquals(67, matcher.beforePercent(List.of("Java", "Spring Boot", "Kubernetes"), profile()));
        assertEquals(100, matcher.beforePercent(List.of("Java"), profile()));
    }

    @Test
    void keywordAppearsAtMostThreeTimesInTailoredResume() {
        TailorDraftJson draft = new TailorDraftJson(6.0, List.of("Strong Java"), List.of(),
                new TailorDraftJson.DraftResume("x", "Summary text",
                        List.of(new TailorDraftJson.DraftSkillGroup("Language", List.of("Java"))),
                        List.of(new TailorDraftJson.DraftExperience("Fake", "FakeCo", "1900", "1901",
                                List.of("Java Java Java Java Java built services"))),
                        List.of(), List.of()));
        var response = postProcessor.process(draft, profile(), job("Java role"),
                new ScoreBreakdownDto(60, 0, 0, 0, 0, 0, List.of("Java"), List.of()), List.of("Java"));
        String counted = response.resume().skills().stream().flatMap(g -> g.items().stream()).reduce("", (a, b) -> a + " " + b)
                + response.resume().experience().stream().flatMap(e -> e.bullets().stream()).reduce("", (a, b) -> a + " " + b);
        assertTrue(matcher.count(counted, "Java") <= 3, counted);
    }
}
