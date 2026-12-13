package com.jobpulse.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/** AiJson diagnostics: failures name the field path, never the resume-derived value. */
class AiJsonTest {

    private final ObjectMapper mapper = AiJson.mapper(new ObjectMapper());

    @Test
    void typeMismatchNamesTheFieldPathWithoutTheValue() {
        String json = "{\"fullName\":\"X\",\"isFresher\":\"definitely\"}";

        assertThatThrownBy(() -> AiJson.parse(json, Profile.class, mapper))
                .isInstanceOf(InvalidAiResponseException.class)
                .hasMessageContaining("isFresher")
                .hasMessageNotContaining("definitely");
    }

    @Test
    void habitShapesAreNormalizedBeforeBinding() {
        String json = "{\"fullName\":\"X\",\"skills\":[\"Java\",\"Spring Boot\",{\"name\":\"Redis\",\"category\":\"Databases\",\"level\":\"expert\"}],"
                + "\"workHistory\":[{\"title\":\"Dev\",\"company\":\"Acme\",\"startDate\":\"2022-01\","
                + "\"endDate\":\"2024-01\",\"months\":\"24 months\",\"bullets\":\"Built APIs\"}],"
                + "\"projects\":[{\"name\":\"Shop\",\"techStack\":\"Java, Redis\",\"summary\":\"s\","
                + "\"bullets\":\"Did a thing\"}]}";

        Profile profile = AiJson.parse(json, Profile.class, mapper);

        assertThat(profile.skills()).extracting(Skill::name).containsExactly("Java", "Spring Boot", "Redis");
        assertThat(profile.skills()).extracting(Skill::category).containsExactly("concept", "concept", "database");
        assertThat(profile.skills()).extracting(Skill::level)
                .containsExactly("intermediate", "intermediate", "advanced");
        assertThat(profile.workHistory().get(0).months()).isEqualTo(24);
        assertThat(profile.workHistory().get(0).bullets()).containsExactly("Built APIs");
        assertThat(profile.projects().get(0).techStack()).containsExactly("Java", "Redis");
        assertThat(profile.projects().get(0).bullets()).containsExactly("Did a thing");
    }

    @Test
    void floatYearsAndQuotedBooleansAreCoerced() {
        String json = "{\"fullName\":\"X\",\"isFresher\":\"true\",\"totalExperienceMonths\":24.0,"
                + "\"education\":[{\"degree\":\"B.Tech\",\"institution\":\"State University\","
                + "\"startYear\":2018.0,\"endYear\":2022}]}";

        Profile profile = AiJson.parse(json, Profile.class, mapper);

        assertThat(profile.isFresher()).isTrue();
        assertThat(profile.totalExperienceMonths()).isEqualTo(24);
        assertThat(profile.education().get(0).startYear()).isEqualTo(2018);
    }
}
