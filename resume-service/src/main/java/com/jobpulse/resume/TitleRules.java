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
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Derives target job titles from the candidate's skills using {@code title-rules.json}. */
@Component
public class TitleRules {

    private record Rule(String title, List<String> allOf, List<String> noneOf) {
    }

    private static final int MAX_TITLES = 4;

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

    public List<String> titles(Collection<String> skills) {
        Set<String> matched = new LinkedHashSet<>();
        for (Rule rule : rules) {
            if (skills.containsAll(rule.allOf()) && rule.noneOf().stream().noneMatch(skills::contains)) {
                matched.add(rule.title());
            }
        }
        if (matched.isEmpty()) {
            return List.of("Software Engineer");
        }
        return matched.stream().limit(MAX_TITLES).toList();
    }

    private static List<String> texts(JsonNode node) {
        List<String> values = new ArrayList<>();
        node.forEach(value -> values.add(value.asText()));
        return List.copyOf(values);
    }
}
