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

    @Test
    void zeroYearsBecomeNull() {
        String json = "{\"fullName\":\"X\","
                + "\"education\":[{\"degree\":\"B.Tech\",\"institution\":\"State University\","
                + "\"startYear\":0,\"endYear\":2024}]}";

        Profile profile = AiJson.parse(json, Profile.class, mapper);

        assertThat(profile.education().get(0).startYear()).isNull();
        assertThat(profile.education().get(0).endYear()).isEqualTo(2024);
    }

    @Test
    void aliasFieldNamesAreMappedToCanonicalFields() {
        String json = "{\"fullName\":\"X\","
                + "\"workHistory\":[{\"jobTitle\":\"Dev\",\"employer\":\"Acme\",\"start\":\"2022-01\","
                + "\"end\":\"2024-01\",\"responsibilities\":[\"Built APIs\",\"Cut costs\"]}],"
                + "\"projects\":[{\"title\":\"Shop\",\"technologies\":\"Java, Redis\",\"summary\":\"s\","
                + "\"highlights\":\"\\u2022 Built checkout\\n\\u2022 Added payments\"}],"
                + "\"education\":[{\"qualification\":\"B.Tech\",\"university\":\"State University\","
                + "\"graduationYear\":\"2024\"}]}";

        Profile profile = AiJson.parse(json, Profile.class, mapper);

        assertThat(profile.workHistory().get(0).title()).isEqualTo("Dev");
        assertThat(profile.workHistory().get(0).company()).isEqualTo("Acme");
        assertThat(profile.workHistory().get(0).startDate()).isEqualTo("2022-01");
        assertThat(profile.workHistory().get(0).endDate()).isEqualTo("2024-01");
        assertThat(profile.workHistory().get(0).bullets()).containsExactly("Built APIs", "Cut costs");
        assertThat(profile.projects().get(0).name()).isEqualTo("Shop");
        assertThat(profile.projects().get(0).techStack()).containsExactly("Java", "Redis");
        assertThat(profile.projects().get(0).bullets()).containsExactly("Built checkout", "Added payments");
        assertThat(profile.education().get(0).degree()).isEqualTo("B.Tech");
        assertThat(profile.education().get(0).institution()).isEqualTo("State University");
        assertThat(profile.education().get(0).endYear()).isEqualTo(2024);
    }
}
