package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import com.jobpulse.common.InternalAuth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

/** Reads jobs from public Ashby job boards (same pattern as Lever/Greenhouse). */
public class AshbySource implements JobSource {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger log = LoggerFactory.getLogger(AshbySource.class);
    // Shared, never closed, platform threads — same reasoning as LeverSource.BOARDS.
    private static final ExecutorService BOARDS = Executors.newCachedThreadPool();

    private final Resilience resilience;
    private final Companies companies;
    private final RestClient client;

    public AshbySource(Resilience resilience, Companies companies) {
        this(resilience, companies, "https://api.ashbyhq.com");
    }

    public AshbySource(Resilience resilience, Companies companies, String baseUrl) {
        this.resilience = resilience;
        this.companies = companies;
        this.client = InternalAuth.restClient(RestClient.builder(), baseUrl);
    }

    @Override
    public String id() {
        return "ashby";
    }

    @Override
    public boolean supports(SearchRequest request) {
        return !companies.slugs(id()).isEmpty();
    }

    @Override
    public List<RawJob> fetch(SearchRequest request) {
        List<String> slugs = companies.slugs(id());
        List<Future<List<RawJob>>> futures = slugs.stream()
                .map(slug -> BOARDS.submit(() -> fetchBoard(slug)))
                .toList();
        List<RawJob> jobs = new ArrayList<>();
        // Shared deadline: a fresh 50s wait per board could sum past the 90s per-source timeout.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        for (int i = 0; i < futures.size(); i++) {
            long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            try {
                jobs.addAll(futures.get(i).get(Math.max(remainingMs, 1), TimeUnit.MILLISECONDS));
            } catch (Exception e) {
                log.warn("Ashby board {} failed: {}", slugs.get(i), e.getClass().getSimpleName());
            }
        }
        return jobs;
    }

    private List<RawJob> fetchBoard(String slug) {
        try {
            String json = resilience.call(id(), () -> client.get()
                    .uri("/posting-api/job-board/{slug}", slug)
                    .retrieve()
                    .body(String.class));
            return map(json, slug);
        } catch (Exception e) {
            // One bad site must not stop the others.
            log.warn("Ashby board {} failed: {}", slug, e.getClass().getSimpleName());
            return List.of();
        }
    }

    List<RawJob> map(String json, String slug) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException("Invalid Ashby response", e);
        }
        JsonNode items = root.path("jobs");
        if (!items.isArray()) {
            return List.of();
        }
        List<RawJob> jobs = new ArrayList<>();
        for (JsonNode item : items) {
            String applyUrl = text(item, "applyUrl");
            if (applyUrl == null) {
                applyUrl = text(item, "jobUrl");
            }
            String location = locationText(item);
            String description = text(item, "descriptionPlain");
            if (description == null) {
                description = HtmlToText.toPlainText(text(item, "descriptionHtml"));
            }
            JsonNode remoteNode = item.get("isRemote");
            boolean remote = remoteNode != null && remoteNode.asBoolean(false)
                    || "remote".equalsIgnoreCase(text(item, "workplaceType"))
                    || JobSource.isRemote(location);
            jobs.add(new RawJob(id(), text(item, "id"), text(item, "title"), slug, location,
                    remote, instant(text(item, "publishedAt")), applyUrl, description,
                    employmentType(text(item, "employmentType")), null));
        }
        return jobs;
    }

    private static String locationText(JsonNode item) {
        JsonNode location = item.get("location");
        if (location == null || location.isNull()) {
            return null;
        }
        // Ashby returns a plain string ("Europe", "Bengaluru, India"); some boards nest {name}.
        if (location.isTextual()) {
            return location.asText();
        }
        return text(location, "name");
    }

    private static Instant instant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String employmentType(String type) {
        if (type == null) {
            return null;
        }
        String value = type.toLowerCase(Locale.ROOT);
        if (value.contains("intern")) {
            return "internship";
        }
        if (value.contains("contract")) {
            return "contract";
        }
        if (value.contains("part")) {
            return "part-time";
        }
        if (value.contains("full")) {
            return "full-time";
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() || !value.isValueNode() ? null : value.asText();
    }
}
