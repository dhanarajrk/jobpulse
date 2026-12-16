package com.jobpulse.matching;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.jobpulse.common.dto.ScoreBreakdownDto;
import com.jobpulse.common.dto.SkillDto;
import com.jobpulse.common.dto.TailorProfileDto;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Defensive cleanups (E2E-found): pipe-suffix artifacts in parsed bullets, repeated education lines, project dates/links plumbing. */
class TailorPostProcessorTest {

    private final SkillCatalog catalog = new SkillCatalog(new JsonMapper());
    private final SkillMatcher skillMatcher = new SkillMatcher(catalog);
    private final KeywordMatcher matcher = new KeywordMatcher(catalog);
    private final TailorPostProcessor postProcessor = new TailorPostProcessor(skillMatcher, catalog, matcher);

    @Test
    void stripsTrailingPipeSegmentMadeOnlyOfKnownSkillsAndKeywords() {
        Set<String> tokens = Set.of("java", "spring boot");
        assertEquals("Built API", TailorPostProcessor.stripKeywordPipeSuffix("Built API | Java, Spring Boot", tokens));
        assertEquals("Built API", TailorPostProcessor.stripKeywordPipeSuffix("Built API | Spring Boot", tokens));
        assertEquals("Built API", TailorPostProcessor.stripKeywordPipeSuffix("Built API |", tokens));
        assertEquals("Built API | Kubernetes", TailorPostProcessor.stripKeywordPipeSuffix("Built API | Kubernetes", tokens));
        assertEquals("Built API | Java, Kubernetes",
                TailorPostProcessor.stripKeywordPipeSuffix("Built API | Java, Kubernetes", tokens));
        assertEquals("No pipe here", TailorPostProcessor.stripKeywordPipeSuffix("No pipe here", tokens));
        assertEquals("Built API", TailorPostProcessor.stripKeywordPipeSuffix("Built API | JAVA", tokens));
    }

    @Test
    void dedupesDegreeThatRepeatsTheFullEducationLine() {
        assertEquals("B.Tech",
                TailorPostProcessor.dedupeDegree("B.Tech, State University, 2018-2022", "State University"));
        assertEquals("B.Tech | somewhere else",
                TailorPostProcessor.dedupeDegree("B.Tech | somewhere else", "Nowhere Institute"));
        assertEquals("B.Tech", TailorPostProcessor.dedupeDegree("B.Tech", "State University"));
        assertEquals("", TailorPostProcessor.dedupeDegree("State University", "State University"));
        assertEquals("B.Tech", TailorPostProcessor.dedupeDegree("B.Tech", null));
        assertEquals("", TailorPostProcessor.dedupeDegree(null, "State University"));
    }

    @Test
    void fallbackPreservesProjectDatesAndLinksAndCleansBulletsAndEducation() {
        var profile = new TailorProfileDto("Test User", "Java Developer", 24, false, List.of("Java Developer"),
                List.of(new SkillDto("Java", "language", "advanced", "Built Java APIs")),
                List.of(new TailorProfileDto.Education("B.Tech, State University, 2018-2022", "State University",
                        2018, 2022)),
                List.of(new TailorProfileDto.ProjectEntry("Shop", List.of("Java"), "Shop service",
                        List.of("Built shop service | Java"), "Jan 2024 - Jun 2024",
                        List.of("https://github.com/test/shop"))),
                List.of(), "IN", "Karnataka", List.of("Bengaluru"), List.of("Java"));

        var response = postProcessor.fallback(profile, KeywordMatcherTest.job("Java role"),
                new ScoreBreakdownDto(60, 0, 0, 0, 0, 0, List.of("Java"), List.of()), List.of("Java"));

        var project = response.resume().projects().get(0);
        assertEquals("Jan 2024 - Jun 2024", project.dates());
        assertEquals(List.of("https://github.com/test/shop"), project.links());
        assertEquals(List.of("Built shop service"), project.bullets());
        assertEquals("B.Tech", response.resume().education().get(0).degree());
        assertTrue(response.resume().education().stream().noneMatch(e -> e.degree().contains("State University")),
                response.resume().education().toString());
    }

    @Test
    void draftOmittingKeywordSkillDoesNotRegressBelowBefore() {
        // Model returns only Java; Spring Boot is a real profile skill + JD keyword, Kubernetes is a gap.
        TailorDraftJson draft = new TailorDraftJson(6.0, List.of(), List.of(),
                new TailorDraftJson.DraftResume("x", "Engineer",
                        List.of(new TailorDraftJson.DraftSkillGroup("Language", List.of("Java"))),
                        List.of(new TailorDraftJson.DraftExperience("Software Engineer", "Acme", "2022-01", "2024-01",
                                List.of("Built services for many users"))),
                        List.of(), List.of()));
        var response = postProcessor.process(draft, KeywordMatcherTest.profile(), KeywordMatcherTest.job("role"),
                new ScoreBreakdownDto(60, 0, 0, 0, 0, 0, List.of("Java"), List.of()),
                List.of("Java", "Spring Boot", "Kubernetes"));

        assertEquals(67, response.beforeAtsMatchPercent());
        assertEquals(response.beforeAtsMatchPercent(), response.atsMatchPercent(), response.toString());
        assertTrue(response.keywords().covered().containsAll(List.of("Java", "Spring Boot")),
                response.keywords().toString());
    }

    @Test
    void rewriteDroppingBulletOnlyKeywordRestoresOriginalBullet() {
        // "webhooks" exists only in an original work bullet (not a listed skill); the rewrite drops it.
        var profile = new TailorProfileDto("Test User", "Java Developer", 24, false, List.of("Java Developer"),
                List.of(new SkillDto("Java", "language", "advanced", "Built Java APIs")),
                List.of(),
                List.of(),
                List.of(new TailorProfileDto.WorkHistory("Software Engineer", "Acme", "2022-01", "2024-01", 24,
                        List.of("Built webhook integrations for payments", "Did things"))),
                "IN", "Karnataka", List.of("Bengaluru"), List.of("Java"));
        TailorDraftJson draft = new TailorDraftJson(6.0, List.of(), List.of(),
                new TailorDraftJson.DraftResume("x", "Engineer",
                        List.of(new TailorDraftJson.DraftSkillGroup("Language", List.of("Java"))),
                        List.of(new TailorDraftJson.DraftExperience("Software Engineer", "Acme", "2022-01", "2024-01",
                                List.of("Built payment services"))),
                        List.of(), List.of()));
        var response = postProcessor.process(draft, profile, KeywordMatcherTest.job("role"),
                new ScoreBreakdownDto(60, 0, 0, 0, 0, 0, List.of("Java"), List.of()),
                List.of("Java", "webhook"));

        assertEquals(100, response.beforeAtsMatchPercent());
        assertEquals(response.beforeAtsMatchPercent(), response.atsMatchPercent(), response.toString());
        assertTrue(response.resume().experience().stream().flatMap(e -> e.bullets().stream())
                .anyMatch(b -> b.toLowerCase().contains("webhook")), response.resume().experience().toString());
    }

    @Test
    void evidenceOnlyKeywordDoesNotRegressBelowBefore() {
        // "webhook" appears only in a skill's evidence text (not a skill name, not any bullet).
        var profile = new TailorProfileDto("Test User", "Java Developer", 24, false, List.of("Java Developer"),
                List.of(new SkillDto("Java", "language", "advanced", "Built Java APIs with webhook callbacks")),
                List.of(),
                List.of(),
                List.of(new TailorProfileDto.WorkHistory("Software Engineer", "Acme", "2022-01", "2024-01", 24,
                        List.of("Built payment services"))),
                "IN", "Karnataka", List.of("Bengaluru"), List.of("Java"));
        TailorDraftJson draft = new TailorDraftJson(6.0, List.of(), List.of(),
                new TailorDraftJson.DraftResume("x", "Engineer",
                        List.of(new TailorDraftJson.DraftSkillGroup("Language", List.of("Java"))),
                        List.of(new TailorDraftJson.DraftExperience("Software Engineer", "Acme", "2022-01", "2024-01",
                                List.of("Built payment services"))),
                        List.of(), List.of()));
        var response = postProcessor.process(draft, profile, KeywordMatcherTest.job("role"),
                new ScoreBreakdownDto(60, 0, 0, 0, 0, 0, List.of("Java"), List.of()),
                List.of("Java", "webhook", "GraphQL"));

        assertEquals(67, response.beforeAtsMatchPercent());
        assertEquals(response.beforeAtsMatchPercent(), response.atsMatchPercent(), response.toString());
        assertTrue(response.keywords().covered().containsAll(List.of("Java", "webhook")),
                response.keywords().toString());
    }
}
