package com.jobpulse.resume;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Derives target job titles from the candidate's skills using {@code title-rules.json}. Rules are
 * additive (no {@code noneOf} exclusions): a React+Node candidate gets Full Stack AND Frontend AND
 * Backend titles, so adjacent specialist roles are searched too, not just the headline role.
 * Language/framework skills with no rule get a generic "{skill} Developer" filler title, so a
 * stack outside the rules file (Golang, .NET, Laravel) still searches its own name.
 */
@Component
public class TitleRules {

    private record Rule(String title, List<String> allOf, List<String> noneOf) {
    }

    // Covered by the Frontend Developer rules; "{skill} Developer" would be noise for these.
    private static final Set<String> DERIVED_SKIP = Set.of("html", "css");

    private final List<Rule> rules;

    public TitleRules(ObjectMapper objectMapper) {
        JsonNode root;
        try (InputStream in = new ClassPathResource("title-rules.json").getInputStream()) {
            root = objectMapper.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException("title-rules.json could not be read", e);
        }
        List<Rule> loaded = new ArrayList<>();
        for (JsonNode node : root) {
            loaded.add(new Rule(node.get("title").asText(),
                    texts(node.path("allOf")),
                    texts(node.path("noneOf"))));
        }
        this.rules = List.copyOf(loaded);
    }

    /** Rule titles only, in file order. Callers cap the total and supply their own fallback. */
    public List<String> titles(Collection<String> skills) {
        // Free-text skill names keep the resume's casing ("autocad"); rules are stored lower-case.
        Set<String> have = new LinkedHashSet<>();
        for (String skill : skills) {
            if (skill != null && !skill.isBlank()) {
                have.add(skill.strip().toLowerCase(Locale.ROOT));
            }
        }
        Set<String> matched = new LinkedHashSet<>();
        for (Rule rule : rules) {
            if (have.containsAll(rule.allOf()) && rule.noneOf().stream().noneMatch(have::contains)) {
                matched.add(rule.title());
            }
        }
        return List.copyOf(matched);
    }

    /** Rule titles, then generic "{skill} Developer" filler for language/framework skills without a rule. */
    public List<String> titles(List<Skill> skills) {
        Set<String> matched = new LinkedHashSet<>(
                titles(skills.stream().map(Skill::name).toList()));
        for (Skill skill : skills) {
            if ((skill.category().equals("language") || skill.category().equals("framework"))
                    && !DERIVED_SKIP.contains(skill.name().toLowerCase(Locale.ROOT))) {
                matched.add(skill.name() + " Developer");
            }
        }
        return List.copyOf(matched);
    }

    private static List<String> texts(JsonNode node) {
        List<String> values = new ArrayList<>();
        node.forEach(value -> values.add(value.asText().toLowerCase(Locale.ROOT)));
        return List.copyOf(values);
    }
}
