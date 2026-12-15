package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;

/**
 * Builds up to eight search queries from the profile (spec 9.4): every target title (headline
 * primary plus skill-inferred adjacent roles) with a rotating seniority synonym, skill-stack
 * combinations, then generic titles as filler. Location is left to each source (Adzuna sends it
 * as its own parameter; JSearch appends it to the query text).
 */
public class QueryGenerator {

    private static final int MAX_QUERIES = 8;
    private static final int MAX_TITLES = 4;

    // Only the two titles named in spec 9.4 are restricted to freshers.
    private static final Set<String> FRESHER_TITLES =
            Set.of("Associate Software Engineer", "Graduate Engineer Trainee");

    // Generic titles below are software roles; only spend queries on them for software-track targets.
    // ("Electrical Engineer" or "Data Analyst" must not trigger Software Engineer queries.)
    private static final List<String> SOFTWARE_TITLE_WORDS = List.of("developer", "software", "programmer",
            "sde", "web", "frontend", "front-end", "backend", "back-end", "full stack", "full-stack", "devops");

    private final List<String> genericTitles;

    public QueryGenerator() {
        this(load());
    }

    public QueryGenerator(List<String> genericTitles) {
        this.genericTitles = List.copyOf(genericTitles);
    }

    public List<String> generate(SearchRequest request) {
        LinkedHashSet<String> queries = new LinkedHashSet<>();
        List<String> titles = distinct(request.targetTitles()).stream().limit(MAX_TITLES).toList();
        List<String> skills = distinct(request.requiredSkills());
        String target = titles.isEmpty() ? null : titles.get(0);
        String topSkill = skills.isEmpty() ? null : skills.get(0);
        List<String> seniority = seniorityTerms(request);
        boolean softwareTitles = titles.stream()
                .anyMatch(title -> SOFTWARE_TITLE_WORDS.stream()
                        .anyMatch(word -> title.toLowerCase(Locale.ROOT).contains(word)));

        if (target != null && topSkill != null) {
            add(queries, target + " " + topSkill);
        }
        // Plain titles first: live JSearch returns full pages for these, while seniority-prefixed
        // phrasing ("junior ...", "entry level ...") matches almost nothing and is filtered locally.
        for (String title : titles) {
            add(queries, title);
        }
        if (skills.size() >= 2) {
            add(queries, skills.get(0) + " " + skills.get(1) + (softwareTitles ? " developer" : ""));
        }
        // One seniority synonym per title, rotated so adjacent titles get different wording.
        for (int i = 0; i < titles.size() && !seniority.isEmpty(); i++) {
            add(queries, seniority.get(i % seniority.size()) + " " + titles.get(i));
        }
        if (softwareTitles && request.isFresher() && !genericTitles.isEmpty()) {
            add(queries, genericTitles.get(0) + " fresher");
        } else if (softwareTitles && topSkill != null && !request.isFresher()) {
            add(queries, topSkill + " developer");
        }
        if (softwareTitles && request.isFresher()) {
            for (String title : genericTitles) {
                if (FRESHER_TITLES.contains(title)) {
                    add(queries, title);
                }
            }
        }
        // A second synonym on the primary title ("entry level ..." / "associate ...") for coverage.
        if (target != null && seniority.size() >= 2) {
            add(queries, seniority.get(1) + " " + target);
        }
        if (softwareTitles && topSkill != null && !genericTitles.isEmpty()) {
            add(queries, genericTitles.get(0) + " " + topSkill);
        }
        if (softwareTitles) {
            for (String title : genericTitles) {
                if (!FRESHER_TITLES.contains(title)) {
                    add(queries, title);
                }
            }
        }
        return queries.stream().limit(MAX_QUERIES).toList();
    }

    /** Seniority synonyms for the candidate's level, derived from experience (never sent to job APIs as a filter). */
    static List<String> seniorityTerms(SearchRequest request) {
        int months = request.totalExperienceMonths();
        if (request.isFresher() || months < 12) {
            return List.of("junior", "entry level", "fresher", "associate", "intern");
        }
        if (months < 36) {
            return List.of("junior", "associate");
        }
        return List.of();
    }

    private static List<String> distinct(List<String> values) {
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        Set<String> keys = new LinkedHashSet<>();
        for (String value : values == null ? List.<String>of() : values) {
            if (value != null && !value.isBlank() && keys.add(value.strip().toLowerCase(Locale.ROOT))) {
                seen.add(value.strip());
            }
        }
        return new ArrayList<>(seen);
    }

    private static void add(LinkedHashSet<String> queries, String query) {
        if (query != null && !query.isBlank()
                && queries.stream().noneMatch(existing -> existing.equalsIgnoreCase(query))) {
            queries.add(query);
        }
    }

    private static List<String> load() {
        try (InputStream in = new ClassPathResource("generic-titles.json").getInputStream()) {
            return List.of(new ObjectMapper().readValue(in, String[].class));
        } catch (IOException e) {
            throw new UncheckedIOException("generic-titles.json could not be read", e);
        }
    }
}
