package com.jobpulse.jobs;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

/** Builds pre-filtered portal URLs from deeplinks.yml (spec 9.3C). Links only; never fetched. */
@Component
public class DeepLinks {

    private static final Map<String, String> INDEED_HOSTS = Map.of(
            "IN", "in.indeed.com", "US", "www.indeed.com", "GB", "uk.indeed.com",
            "CA", "ca.indeed.com", "AU", "au.indeed.com", "SG", "sg.indeed.com",
            "DE", "de.indeed.com", "AE", "ae.indeed.com", "NZ", "nz.indeed.com", "NL", "nl.indeed.com");

    private final Map<String, String> templates;

    public DeepLinks() {
        this(load());
    }

    DeepLinks(Map<String, String> templates) {
        this.templates = new LinkedHashMap<>(templates);
    }

    public List<PortalLink> build(String keywords, String location, int maxAgeDays, String country) {
        String words = blank(keywords);
        String place = blank(location);
        return templates.entrySet().stream()
                .map(entry -> new PortalLink(entry.getKey(), fill(entry.getValue(), words, place,
                        maxAgeDays, country)))
                .toList();
    }

    private static String fill(String template, String keywords, String location, int days, String country) {
        return template
                .replace("{keywords}", encode(keywords))
                .replace("{location}", encode(location))
                .replace("{days}", Integer.toString(days))
                .replace("{seconds}", Long.toString(days * 86400L))
                .replace("{slug}", slug(keywords))
                .replace("{host}", INDEED_HOSTS.getOrDefault(
                        country == null ? "IN" : country.strip().toUpperCase(Locale.ROOT), "www.indeed.com"));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String slug(String value) {
        String slug = value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return slug.isEmpty() ? "jobs" : slug;
    }

    private static String blank(String value) {
        return value == null ? "" : value.strip();
    }

    private static Map<String, String> load() {
        try (InputStream in = new ClassPathResource("deeplinks.yml").getInputStream()) {
            Object loaded = new Yaml().load(in);
            Map<String, String> result = new LinkedHashMap<>();
            if (loaded instanceof Map<?, ?> root) {
                root.forEach((key, value) -> result.put(String.valueOf(key), String.valueOf(value)));
            }
            return result;
        } catch (IOException e) {
            throw new UncheckedIOException("deeplinks.yml could not be read", e);
        }
    }
}
