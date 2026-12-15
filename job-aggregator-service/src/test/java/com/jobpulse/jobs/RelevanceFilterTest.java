package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class RelevanceFilterTest {

    private final RelevanceFilter filter = new RelevanceFilter();

    private static Job job(String title, String hint, List<String> skills) {
        return job(title, hint, skills, "description");
    }

    private static Job job(String title, String hint, List<String> skills, String description) {
        return new Job("id", "jsearch", title, "Acme", "Bengaluru, India", "IN", "Karnataka",
                "Bengaluru", false, null, hint, description, "https://example.com", null, null, skills);
    }

    private static SearchRequest fresher(boolean includeSeniorRoles) {
        return new SearchRequest("IN", null, null, null, 7, false, includeSeniorRoles,
                List.of("Full Stack Developer", "Frontend Developer"),
                List.of("React", "Node.js", "TypeScript"), 0, true);
    }

    @Test
    void adjacentTitleNamingAMatchedSkillSurvivesOnOneSkill() {
        // Title similarity to every target is low, but the title names the matched skill.
        Job reactRole = job("React Developer", null, List.of("React"));
        Job uiRole = job("UI Engineer", null, List.of("React"));

        assertThat(filter.keep(reactRole, fresher(false))).isTrue();
        // No shared meaningful word and no skill in the title: one skill is not enough.
        assertThat(filter.keep(uiRole, fresher(false))).isFalse();
    }

    @Test
    void seniorTitleIsDroppedForFresherEvenWithLowHintUnlessOptedIn() {
        Job staffRole = job("Staff Software Engineer", "1", List.of("React", "Node.js"));

        assertThat(filter.keep(staffRole, fresher(false))).isFalse();
        assertThat(filter.keep(staffRole, fresher(true))).isTrue();
    }

    @Test
    void twoMatchedSkillsKeepUnrelatedTitleSeniorityAside() {
        Job backendRole = job("Backend Developer", null, List.of("Node.js", "TypeScript"));

        assertThat(filter.keep(backendRole, fresher(false))).isTrue();
    }

    private static SearchRequest request(List<String> titles, List<String> skills) {
        return new SearchRequest("IN", null, null, null, 7, false, false, titles, skills, 12, false);
    }

    @Test
    void aiTitleSynonymKeepsMachineLearningJobOnOneMatchedSkill() {
        Job mlRole = job("Machine Learning Engineer", null, List.of("Python"));

        assertThat(filter.keep(mlRole, request(List.of("AI Engineer"), List.of("Python", "TensorFlow"))))
                .isTrue();
    }

    @Test
    void softSkillsAloneDoNotKeepAJob() {
        Job softOnly = job("Backend Developer", null, List.of("Communication", "Teamwork"));

        assertThat(filter.keep(softOnly, request(List.of("Full Stack Developer"),
                List.of("Java", "React", "Communication", "Teamwork")))).isFalse();
    }

    @Test
    void candidateSkillPhrasesInDescriptionKeepJobWithoutCatalogDetection() {
        Job embeddedRole = job("Embedded Systems Engineer", null, List.of(),
                "Work with CAN Bus and FreeRTOS on automotive ECUs.");

        assertThat(filter.keep(embeddedRole, request(List.of("Embedded Systems Engineer"),
                List.of("CAN Bus", "FreeRTOS", "Embedded C")))).isTrue();
    }

    @Test
    void exactNicheTitleKeepsJobWithNoMatchedSkillsButGenericTitleDoesNot() {
        Job electricalRole = job("Electrical Engineer", null, List.of(),
                "Design power distribution systems.");
        Job genericRole = job("Software Engineer", null, List.of(), "General coding role.");
        SearchRequest request = request(List.of("Electrical Engineer"), List.of("PLC", "AutoCAD"));

        assertThat(filter.keep(electricalRole, request)).isTrue();
        assertThat(filter.keep(genericRole, request)).isFalse();
    }
}
