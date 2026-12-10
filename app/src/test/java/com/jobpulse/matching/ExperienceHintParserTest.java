package com.jobpulse.matching;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ExperienceHintParserTest {

    private final ExperienceHintParser parser = new ExperienceHintParser();

    @Test
    void parsesYearRange() {
        assertThat(parser.parse("0-2 years", "")).isEqualTo(new ExperienceRequirement(false, 0));
    }

    @Test
    void parsesFresherFromDescription() {
        assertThat(parser.parse(null, "We hire fresher engineers"))
                .isEqualTo(new ExperienceRequirement(true, 0));
    }

    @Test
    void parsesPlusYearsFromDescription() {
        assertThat(parser.parse(null, "Need 5+ years of Java")).isEqualTo(new ExperienceRequirement(false, 5));
    }

    @Test
    void parsesPlainYears() {
        assertThat(parser.parse("3 years", "")).isEqualTo(new ExperienceRequirement(false, 3));
    }
}
