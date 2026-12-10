package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;

/** Builds up to eight search queries from the profile (spec 9.4). */
public class QueryGenerator {

    private static final int MAX_QUERIES = 8;

    // Only the two titles named in spec 9.4 are restricted to freshers.
    private static final Set<String> FRESHER_TITLES =
            Set.of("Associate Software Engineer", "Graduate Engineer Trainee");

    private final List<String> genericTitles;

    public QueryGenerator() {
        this(load());
    }

    public QueryGenerator(List<String> genericTitles) {
        this.genericTitles = List.copyOf(genericTitles);
    }

    public List<String> generate(SearchRequest request) {
        LinkedHashSet<String> queries = new LinkedHashSet<>();
        String target = first(request.targetTitles());
        String topSkill = first(request.requiredSkills());
        if (target != null && topSkill != null) {
            add(queries, target + " " + topSkill);
        }
        if (request.isFresher() && target != null) {
            add(queries, target + " fresher");
        }
        if (request.requiredSkills().size() >= 2) {
            add(queries, request.requiredSkills().get(0) + " " + request.requiredSkills().get(1) + " developer");
        }
        if (topSkill != null && !genericTitles.isEmpty()) {
            add(queries, genericTitles.get(0) + " " + topSkill);
        }
        if (request.isFresher()) {
            for (String title : genericTitles) {
                if (FRESHER_TITLES.contains(title)) {
                    add(queries, title);
                }
            }
        }
        for (String title : genericTitles) {
            if (!FRESHER_TITLES.contains(title)) {
                add(queries, title);
            }
        }
        return queries.stream().limit(MAX_QUERIES).toList();
    }

    private static void add(LinkedHashSet<String> queries, String query) {
        if (query != null && !query.isBlank()
                && queries.stream().noneMatch(existing -> existing.equalsIgnoreCase(query))) {
            queries.add(query);
        }
    }

    private static String first(List<String> values) {
        return values.stream().filter(value -> value != null && !value.isBlank()).findFirst().orElse(null);
    }

    private static List<String> load() {
        try (InputStream in = new ClassPathResource("generic-titles.json").getInputStream()) {
            return List.of(new ObjectMapper().readValue(in, String[].class));
        } catch (IOException e) {
            throw new UncheckedIOException("generic-titles.json could not be read", e);
        }
    }
}
