package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import com.jobpulse.common.InternalAuth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

/** Reads jobs from public Greenhouse boards (spec 9.3). */
public class GreenhouseSource implements JobSource {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger log = LoggerFactory.getLogger(GreenhouseSource.class);
    // Shared, never closed (close() waits for abandoned slow reads forever), platform threads:
    // virtual carriers pin on HttpURLConnection reads and this container has 1 CPU.
    private static final ExecutorService BOARDS = Executors.newCachedThreadPool();

    private final Resilience resilience;
    private final Companies companies;
    private final RestClient client;

    public GreenhouseSource(Resilience resilience, Companies companies) {
        this(resilience, companies, "https://boards-api.greenhouse.io");
    }

    public GreenhouseSource(Resilience resilience, Companies companies, String baseUrl) {
        this.resilience = resilience;
        this.companies = companies;
        this.client = InternalAuth.restClient(RestClient.builder(), baseUrl);
    }

    @Override
    public String id() {
        return "greenhouse";
    }

    @Override
    public boolean supports(SearchRequest request) {
        return !companies.slugs(id()).isEmpty();
    }

    @Override
    public List<RawJob> fetch(SearchRequest request) {
        // Boards in parallel on virtual threads: sequential multi-MB downloads burned the per-source
        // budget and starved the other sources sharing the search.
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
                log.warn("Greenhouse board {} failed: {}", slugs.get(i), e.getClass().getSimpleName());
            }
        }
        return jobs;
    }

    private List<RawJob> fetchBoard(String slug) {
        try {
            String json = resilience.call(id(), () -> client.get()
                    .uri("/v1/boards/{slug}/jobs?content=true", slug)
                    .retrieve()
                    .body(String.class));
            return map(json);
        } catch (Exception e) {
            // One bad board must not stop the others.
            log.warn("Greenhouse board {} failed: {}", slug, e.getClass().getSimpleName());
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
            throw new UncheckedIOException("Invalid Greenhouse response", e);
        }
        JsonNode items = root.path("jobs");
        if (!items.isArray()) {
            return List.of();
        }
        List<RawJob> jobs = new ArrayList<>();
        for (JsonNode item : items) {
            JsonNode id = item.get("id");
            String location = text(item.path("location"), "name");
            jobs.add(new RawJob(id(), id == null || id.isNull() ? null : id.asText(),
                    text(item, "title"), text(item, "company_name"), location,
                    JobSource.isRemote(location), postedAt(item), text(item, "absolute_url"),
                    text(item, "content"), null, null));
        }
        return jobs;
    }

    private static Instant postedAt(JsonNode item) {
        String value = text(item, "first_published");
        if (value == null) {
            value = text(item, "updated_at");
        }
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
