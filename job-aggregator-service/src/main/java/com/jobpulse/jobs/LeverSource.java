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

/** Reads jobs from public Lever postings (spec 9.3). */
public class LeverSource implements JobSource {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger log = LoggerFactory.getLogger(LeverSource.class);
    // Shared, never closed (close() waits for abandoned slow reads forever), platform threads:
    // virtual carriers pin on HttpURLConnection reads and this container has 1 CPU.
    private static final ExecutorService BOARDS = Executors.newCachedThreadPool();

    private final Resilience resilience;
    private final Companies companies;
    private final RestClient client;

    public LeverSource(Resilience resilience, Companies companies) {
        this(resilience, companies, "https://api.lever.co");
    }

    public LeverSource(Resilience resilience, Companies companies, String baseUrl) {
        this.resilience = resilience;
        this.companies = companies;
        this.client = InternalAuth.restClient(RestClient.builder(), baseUrl);
    }

    @Override
    public String id() {
        return "lever";
    }

    @Override
    public boolean supports(SearchRequest request) {
        return !companies.slugs(id()).isEmpty();
    }

    @Override
    public List<RawJob> fetch(SearchRequest request) {
        // Boards in parallel on virtual threads: sequential slugs burned the per-source budget even
        // when every board answered fine (6 boards x ~2s > the old 8s source timeout).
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
                log.warn("Lever board {} failed: {}", slugs.get(i), e.getClass().getSimpleName());
            }
        }
        return jobs;
    }

    private List<RawJob> fetchBoard(String slug) {
        try {
            String json = resilience.call(id(), () -> client.get()
                    .uri("/v0/postings/{slug}?mode=json", slug)
                    .retrieve()
                    .body(String.class));
            return map(json);
        } catch (Exception e) {
            // One bad site must not stop the others.
            log.warn("Lever board {} failed: {}", slug, e.getClass().getSimpleName());
            return List.of();
        }
    }

    List<RawJob> map(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException("Invalid Lever response", e);
        }
        if (!root.isArray()) {
            return List.of();
        }
        List<RawJob> jobs = new ArrayList<>();
        for (JsonNode item : root) {
            JsonNode categories = item.path("categories");
            String location = text(categories, "location");
            String applyUrl = text(item, "applyUrl");
            if (applyUrl == null) {
                applyUrl = text(item, "hostedUrl");
            }
            String description = text(item, "descriptionPlain");
            if (description == null) {
                description = HtmlToText.toPlainText(text(item, "description"));
            }
            JsonNode created = item.get("createdAt");
            Instant postedAt = created != null && !created.isNull() && created.asLong() > 0
                    ? Instant.ofEpochMilli(created.asLong()) : null;
            jobs.add(new RawJob(id(), text(item, "id"), text(item, "text"), text(item, "company"), location,
                    "remote".equalsIgnoreCase(text(item, "workplaceType")) || JobSource.isRemote(location),
                    postedAt, applyUrl, description, employmentType(text(categories, "commitment")), null));
        }
        return jobs;
    }

    private static String employmentType(String commitment) {
        if (commitment == null) {
            return null;
        }
        String value = commitment.toLowerCase(Locale.ROOT);
        if (value.contains("intern")) {
            return "internship";
        }
        if (value.contains("contract")) {
            return "contract";
        }
        if (value.contains("full")) {
            return "full-time";
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
