package com.jobpulse.matching;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Generic titles from generic-titles.json: a title like "Software Engineer 1" stays generic. */
@Component
public class GenericTitles {

    private final List<String> titles;
    private final TitleMatcher titleMatcher = new TitleMatcher();

    public GenericTitles(ObjectMapper objectMapper) {
        List<String> loaded = new ArrayList<>();
        try (InputStream in = new ClassPathResource("generic-titles.json").getInputStream()) {
            for (JsonNode node : objectMapper.readTree(in)) {
                loaded.add(node.asText());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("generic-titles.json could not be read", e);
        }
        this.titles = List.copyOf(loaded);
    }

    public boolean matches(String title) {
        if (title == null || title.isBlank()) {
            return false;
        }
        String value = title.toLowerCase(Locale.ROOT);
        return titles.stream().anyMatch(generic -> value.contains(generic.toLowerCase(Locale.ROOT))
                || titleMatcher.ratio(title, generic) >= 0.8);
    }
}
