package com.jobpulse.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class TitleMatcherTest {

    private final TitleMatcher matcher = new TitleMatcher();

    @Test
    void identicalTitlesScoreOne() {
        assertThat(matcher.ratio("Java Developer", "java developer")).isEqualTo(1.0);
    }

    @Test
    void javaAndJavaScriptShareNoTokens() {
        assertThat(matcher.ratio("Java", "JavaScript")).isEqualTo(0.0);
    }

    @Test
    void aiAndMachineLearningTitlesShareSynonymToken() {
        assertThat(matcher.ratio("AI Engineer", "Machine Learning Engineer")).isGreaterThan(0.3);
        assertThat(matcher.ratio("AI Engineer", "Pastry Chef")).isEqualTo(0.0);
    }

    @Test
    void embeddedElectricalAndSupportSynonymsShareTokens() {
        assertThat(matcher.ratio("Embedded Systems Engineer", "Firmware Engineer")).isGreaterThan(0.3);
        assertThat(matcher.ratio("Electrical Engineer", "Electronics Engineer")).isGreaterThan(0.3);
        assertThat(matcher.ratio("Support Engineer", "Helpdesk Executive")).isGreaterThan(0.3);
        assertThat(matcher.ratio("Electrical Engineer", "Pastry Chef")).isEqualTo(0.0);
    }

    @Test
    void partialOverlapIsScaled() {
        assertThat(matcher.ratio("Java Backend Developer", "Java Developer")).isCloseTo(2.0 / 3, within(0.001));
    }
}
