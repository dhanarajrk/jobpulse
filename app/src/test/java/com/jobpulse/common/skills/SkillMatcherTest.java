package com.jobpulse.common.skills;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class SkillMatcherTest {

    private final SkillCatalog catalog = new SkillCatalog(new ObjectMapper());
    private final SkillMatcher matcher = new SkillMatcher(catalog);
    private final SkillNormalizer normalizer = new SkillNormalizer(catalog);

    @Test
    void javaDoesNotMatchInsideJavaScript() {
        List<String> names = names(matcher.find("JavaScript developer with NodeJS"));

        assertThat(names).contains("JavaScript", "Node.js").doesNotContain("Java");
    }

    @Test
    void handlesSpecialCharacters() {
        List<String> names = names(matcher.find("C++ and .NET services, plus Node.js"));

        assertThat(names).contains("C++", ".NET", "Node.js");
    }

    @Test
    void normalizesAliasesToCanonicalNames() {
        assertThat(normalizer.normalize("Springboot")).isEqualTo("Spring Boot");
        assertThat(normalizer.normalize("spring boot")).isEqualTo("Spring Boot");
        assertThat(normalizer.normalize("NodeJS")).isEqualTo("Node.js");
        assertThat(normalizer.normalize("nonsense")).isNull();
    }

    private static List<String> names(List<SkillEntry> entries) {
        return entries.stream().map(SkillEntry::name).toList();
    }
}
