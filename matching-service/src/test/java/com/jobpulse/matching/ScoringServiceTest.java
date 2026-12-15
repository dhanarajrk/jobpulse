package com.jobpulse.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import com.jobpulse.common.skills.SkillNormalizer;
import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.SkillDto;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScoringServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private final ObjectMapper mapper = new ObjectMapper();
    private final SkillCatalog catalog = new SkillCatalog(mapper);
    private final Scorer scorer = new ScoringService(new SkillMatcher(catalog), new SkillNormalizer(catalog),
            new GenericTitles(mapper));

    @Test
    void perfectMatchScoresNear100() {
        ProfileDto profile = profile(24, false, List.of("Java Backend Developer"),
                List.of(skill("Java", "advanced"), skill("Spring Boot", "advanced"), skill("React", "advanced")),
                "Karnataka", List.of("Bangalore"));
        JobDto job = job("perfect", "Java Backend Developer", "Java Spring Boot React", "2 years",
                "Karnataka", "Bangalore", false, NOW);

        ScoredJob scored = scorer.score(profile, job, NOW);

        assertThat(scored.score()).isCloseTo(100, within(0.01));
        assertThat(scored.reasons()).hasSizeBetween(2, 3);
    }

    @Test
    void fresherProfileGetsZeroForFivePlusYears() {
        ProfileDto profile = profile(0, true, List.of("Java Developer"), List.of(skill("Java", "advanced")),
                "Karnataka", List.of("Bangalore"));
        JobDto job = job("senior", "Java Developer", "Java Spring Boot", "5+ years", "Karnataka", "Bangalore",
                false, NOW);

        assertThat(scorer.score(profile, job, NOW).breakdown().components().experience()).isEqualTo(0);
    }

    @Test
    void sameInputAlwaysGivesSameScore() {
        ProfileDto profile = profile(18, false, List.of("Java Developer"), List.of(skill("Java", "advanced")),
                "Karnataka", List.of("Bangalore"));
        JobDto job = job("stable", "Java Developer", "Java Docker", "1-3 years", "Karnataka", "Bangalore", false, NOW);

        assertThat(scorer.score(profile, job, NOW)).isEqualTo(scorer.score(profile, job, NOW));
    }

    @Test
    void javaDoesNotMatchJavaScript() {
        ProfileDto profile = profile(0, true, List.of("Frontend Developer"), List.of(skill("Java", "advanced")),
                "Karnataka", List.of("Bangalore"));
        JobDto job = job("js", "Frontend Developer", "JavaScript React", null, "Karnataka", "Bangalore", false, NOW);

        ScoredJob scored = scorer.score(profile, job, NOW);

        assertThat(scored.matchedSkills()).doesNotContain("Java");
        assertThat(scored.missingSkills()).contains("JavaScript");
    }

    @Test
    void remoteJobWithoutRemoteAcceptanceLosesLocationPoints() {
        ProfileDto profile = profile(24, false, List.of("Java Developer"), List.of(skill("Java", "advanced")),
                "Karnataka", List.of("Bangalore"));
        JobDto job = job("remote", "Java Developer", "Java", null, null, null, true, NOW);

        assertThat(scorer.score(profile, job, NOW).breakdown().components().location()).isEqualTo(0);
    }

    @Test
    void genericTitleGetsFullPointsAtSeventyPercentOverlap() {
        List<String> ten = List.of("Java", "React", "Docker", "AWS", "Redis", "Git", "Python",
                "Kubernetes", "MongoDB", "Angular");
        ProfileDto profile = profile(24, false, List.of("Java Backend Developer"),
                ten.subList(0, 7).stream().map(name -> skill(name, "advanced")).toList(),
                "Karnataka", List.of("Bangalore"));
        JobDto job = job("generic", "Software Engineer 1", String.join(" ", ten), "2 years",
                "Karnataka", null, false, NOW);

        ScoredJob scored = scorer.score(profile, job, NOW);

        assertThat(scored.breakdown().components().title()).isEqualTo(10);
        assertThat(scored.breakdown().components().skill()).isCloseTo(35, within(0.01));
        assertThat(scored.missingSkills()).contains("Kubernetes", "MongoDB", "Angular");
    }

    @Test
    void jobInCandidateStateOutscoresJobElsewhereInCountry() {
        ProfileDto profile = profile(24, false, List.of("Java Developer"), List.of(skill("Java", "advanced")),
                "Karnataka", List.of("Bangalore"));
        JobDto inState = job("state", "Java Developer", "Java", null, "Karnataka", null, false, NOW);
        JobDto elsewhere = job("other", "Java Developer", "Java", null, "Maharashtra", null, false, NOW);

        ScoredJob first = scorer.score(profile, inState, NOW);
        ScoredJob second = scorer.score(profile, elsewhere, NOW);

        assertThat(first.breakdown().components().location()).isEqualTo(8);
        assertThat(second.breakdown().components().location()).isEqualTo(5);
        assertThat(first.score()).isGreaterThan(second.score());
    }

    @Test
    void newerJobOutscoresOlderOne() {
        ProfileDto profile = profile(24, false, List.of("Java Developer"), List.of(skill("Java", "advanced")),
                "Karnataka", List.of("Bangalore"));
        JobDto older = job("old", "Java Developer", "Java", null, "Karnataka", null, false,
                NOW.minus(Duration.ofDays(2)));
        JobDto newer = job("new", "Java Developer", "Java", null, "Karnataka", null, false, NOW);

        List<ScoredJob> ranked = scorer.rank(profile, List.of(older, newer), NOW);

        assertThat(ranked.get(0).job().id()).isEqualTo("new");
        assertThat(ranked.get(0).score()).isGreaterThan(ranked.get(1).score());
    }

    @Test
    void beginnerSkillGetsPartialCredit() {
        ProfileDto profile = profile(0, true, List.of("Java Developer"), List.of(skill("Java", "beginner")),
                "Karnataka", List.of("Bangalore"));
        JobDto job = job("beginner", "Java Developer", "Java", null, "Karnataka", "Bangalore", false, NOW);

        assertThat(scorer.score(profile, job, NOW).breakdown().components().skill()).isCloseTo(20, within(0.01));
    }

    @Test
    void exoticCandidateSkillsMatchByPhraseInJobText() {
        ProfileDto profile = profile(24, false, List.of("Embedded Systems Engineer"),
                List.of(skill("CAN Bus", "intermediate"), skill("Zigbee Protocol", "beginner")),
                "Karnataka", List.of("Bangalore"));
        JobDto job = job("exotic", "Embedded Systems Engineer",
                "We need CAN Bus and Zigbee Protocol experience for ECU work.", null,
                "Karnataka", "Bangalore", false, NOW);

        var scored = scorer.score(profile, job, NOW);

        assertThat(scored.breakdown().matched())
                .anyMatch(name -> name.equalsIgnoreCase("can bus"))
                .anyMatch(name -> name.equalsIgnoreCase("zigbee protocol"));
    }

    private static ProfileDto profile(int months, boolean fresher, List<String> targetTitles, List<SkillDto> skills,
            String state, List<String> preferred) {
        return new ProfileDto("Test User", months, fresher, targetTitles, skills,
                "IN", state, preferred, List.of());
    }

    private static SkillDto skill(String name, String level) {
        return new SkillDto(name, "language", level, "");
    }

    private static JobDto job(String id, String title, String description, String experienceHint, String state,
            String city, boolean remote, Instant postedAt) {
        return new JobDto(id, "test", title, "Acme", city == null ? state : city, "IN", state, city, remote,
                "full-time", experienceHint, description, "https://example.com/" + id, postedAt, NOW, List.of());
    }
}
