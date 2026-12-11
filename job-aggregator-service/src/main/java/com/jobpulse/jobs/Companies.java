package com.jobpulse.jobs;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

/** Company slugs per ATS board, loaded from companies.yml. */
public class Companies {

    private final Map<String, List<String>> slugs;

    public Companies() {
        this(load());
    }

    public Companies(Map<String, List<String>> slugs) {
        this.slugs = Map.copyOf(slugs);
    }

    public List<String> slugs(String sourceId) {
        return slugs.getOrDefault(sourceId, List.of());
    }

    private static Map<String, List<String>> load() {
        try (InputStream in = new ClassPathResource("companies.yml").getInputStream()) {
            Object loaded = new Yaml().load(in);
            Map<String, List<String>> result = new LinkedHashMap<>();
            if (loaded instanceof Map<?, ?> root) {
                root.forEach((key, value) -> {
                    if (key instanceof String id && value instanceof List<?> values) {
                        result.put(id, values.stream().map(String::valueOf).toList());
                    }
                });
            }
            return result;
        } catch (IOException e) {
            throw new UncheckedIOException("companies.yml could not be read", e);
        }
    }
}
