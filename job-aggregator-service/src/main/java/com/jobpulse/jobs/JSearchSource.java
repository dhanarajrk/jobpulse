package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.stream.Collectors;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import com.jobpulse.common.InternalAuth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;

/**
 * Jobs from the JSearch API (OpenWeb Ninja direct; Google Jobs aggregate, official API, no scraping here).
 * Runs every QueryGenerator query, follows {@code data.cursor} pagination, and never sends
 * {@code job_requirements} (upstream often leaves experience metadata blank, which would drop
 * valid postings): seniority is filtered locally by the normalizer/RelevanceFilter instead.
 */
public class JSearchSource implements JobSource {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger log = LoggerFactory.getLogger(JSearchSource.class);
    // shortcut: one page per query balances recall against the 200 req/month key budget.
    private static final int MAX_PAGES_PER_QUERY = 1;
    // Live calls take ~5-20s each, so queries run in parallel and this budget keeps the whole
    // source inside the 90s per-source timeout: partial results beat a TimeoutException that drops all.
    private static final Duration FETCH_BUDGET = Duration.ofSeconds(70);
    // shortcut: cap in-flight calls at 5 (host 8-parallel probe was fine; quota rotation absorbs 429 bursts).
    private static final java.util.concurrent.Semaphore API_GATE = new java.util.concurrent.Semaphore(5);

    private final Resilience resilience;
    private final QueryGenerator queries;
    private final RestClient client;
    // Primary key first, then JSEARCH_API_KEY_SECOND: monthly-quota rotation happens in fetchQuery.
    private final List<String> apiKeys;
    private final AtomicInteger keyIndex = new AtomicInteger();

    public JSearchSource() {
        // 25s per attempt: legitimate JSearch responses take up to ~21s; the shared 15s cap aborted
        // them client-side (dashboard still logged 200s) and burned all retries on one page.
        this(apiKeyFromEnv(), "https://api.openwebninja.com", new Resilience(Duration.ofSeconds(25), true), new QueryGenerator());
    }

    JSearchSource(String apiKey, String baseUrl, Resilience resilience) {
        this(apiKey, baseUrl, resilience, new QueryGenerator());
    }

    JSearchSource(String apiKey, String baseUrl, Resilience resilience, QueryGenerator queries) {
        this(keysWithFallback(apiKey), baseUrl, resilience, queries);
    }

    JSearchSource(List<String> apiKeys, String baseUrl, Resilience resilience, QueryGenerator queries) {
        this.apiKeys = sanitizeKeys(apiKeys);
        this.resilience = resilience;
        this.queries = queries;
        // Socket read timeout sits just above the 25s attempt deadline: slow-but-valid responses
        // complete, and an abandoned attempt frees its socket within seconds instead of hanging.
        this.client = InternalAuth.restClient(RestClient.builder(), baseUrl, Duration.ofSeconds(30));
    }

    private static List<String> keysWithFallback(String primary) {
        List<String> keys = new ArrayList<>();
        keys.add(primary);
        keys.add(secondKeyFromEnv());
        keys.add(thirdKeyFromEnv());
        return keys;
    }

    private static List<String> sanitizeKeys(List<String> keys) {
        List<String> clean = new ArrayList<>();
        if (keys != null) {
            for (String key : keys) {
                if (key != null && !key.isBlank() && !clean.contains(key.strip())) {
                    clean.add(key.strip());
                }
            }
        }
        return List.copyOf(clean);
    }

    /** Fallback key for when the primary key's monthly quota runs out (see quotaExhausted). */
    private static String secondKeyFromEnv() {
        String key = System.getenv("JSEARCH_API_KEY_SECOND");
        return key == null || key.isBlank() ? null : key.strip();
    }

    /** Third fallback key, same rotation as the second (see quotaExhausted). */
    private static String thirdKeyFromEnv() {
        String key = System.getenv("JSEARCH_API_KEY_THIRD");
        return key == null || key.isBlank() ? null : key.strip();
    }

    /** JSEARCH_API_KEY first, RAPIDAPI_KEY (the name notebooks use) as fallback; trimmed, blank means unset. */
    private static String apiKeyFromEnv() {
        String key = System.getenv("JSEARCH_API_KEY");
        if (key == null || key.isBlank()) {
            key = System.getenv("RAPIDAPI_KEY");
        }
        return key == null || key.isBlank() ? null : key.strip();
    }

    @Override
    public String id() {
        return "jsearch";
    }

    @Override
    public boolean supports(SearchRequest request) {
        return !apiKeys.isEmpty();
    }

    private String currentKey() {
        return apiKeys.get(Math.min(keyIndex.get(), apiKeys.size() - 1));
    }

    /** Move to the next key (primary quota exhausted); false when already on the last key. */
    private boolean advanceKey() {
        int cur = keyIndex.get();
        if (cur + 1 >= apiKeys.size()) {
            return false;
        }
        keyIndex.compareAndSet(cur, cur + 1); // if another thread rotated first, retrying still uses the new key
        return true;
    }

    /** Monthly-quota exhaustion surfaces as HTTP 429 (or a 403 quota body); both mean "rotate keys", not "give up". */
    static boolean quotaExhausted(Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause()) {
            if (e instanceof HttpStatusCodeException http) {
                if (http.getStatusCode().value() == 429) {
                    return true;
                }
                if (http.getStatusCode().value() == 403 && mentionsQuota(http.getResponseBodyAsString())) {
                    return true;
                }
            }
            if (mentionsQuota(e.getMessage())) {
                return true;
            }
        }
        return false;
    }

    private static boolean mentionsQuota(String text) {
        if (text == null) {
            return false;
        }
        String value = text.toLowerCase(Locale.ROOT);
        return value.contains("quota") || (value.contains("exceed") && value.contains("limit"));
    }

    @Override
    public List<RawJob> fetch(SearchRequest request) {
        if (!supports(request)) {
            return List.of();
        }
        List<String> generated = queries.generate(request);
        if (generated.isEmpty()) {
            // No titles/skills to build queries from: one broad fallback query.
            generated = List.of("jobs");
        }
        long deadline = System.nanoTime() + FETCH_BUDGET.toNanos();
        // Queries in parallel (each API call takes seconds); merged in query order so dedupe stays deterministic.
        var exec = Executors.newVirtualThreadPerTaskExecutor();
        List<Future<List<RawJob>>> futures = new ArrayList<>();
        for (String query : generated) {
            String whereQuery = withWhere(query, request);
            futures.add(exec.submit(() -> fetchQuery(whereQuery, request, deadline)));
        }
        List<List<RawJob>> perQuery = new ArrayList<>();
        for (Future<List<RawJob>> future : futures) {
            long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            try {
                perQuery.add(future.get(Math.max(remainingMs, 1), TimeUnit.MILLISECONDS));
            } catch (Exception e) {
                // Budget spent or query failed (already logged per query): keep the other queries' jobs.
                log.warn("JSearch query did not finish in budget: {}", e.getClass().getSimpleName());
            }
        }
        exec.shutdown(); // do not await: straggler virtual threads finish (or fail) in the background
        Map<String, RawJob> byKey = new LinkedHashMap<>();
        for (List<RawJob> jobs : perQuery) {
            for (RawJob job : jobs) {
                byKey.putIfAbsent(key(job), job);
            }
        }
        return List.copyOf(byKey.values());
    }

    /** One query, following data.cursor until it is null (or repeats), capped per query and by the fetch deadline. */
    private List<RawJob> fetchQuery(String query, SearchRequest request, long deadlineNanos) {
        List<RawJob> collected = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < MAX_PAGES_PER_QUERY; page++) {
            if (System.nanoTime() - deadlineNanos > 0) {
                break;
            }
            String current = cursor;
            String json = null;
            // Retry the same page on the fallback key when the current key's monthly quota is exhausted.
            while (true) {
                String keyUsed = currentKey();
                try {
                    long waitMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());
                    if (waitMs <= 0 || !API_GATE.tryAcquire(waitMs, TimeUnit.MILLISECONDS)) {
                        return collected; // budget spent waiting for a permit: keep earlier pages, stop calling
                    }
                    try {
                        json = resilience.call(id(), () -> client.get()
                                .uri(uriBuilder -> {
                                    var uri = uriBuilder.path("/jsearch/search-v2")
                                            .queryParam("query", query)
                                            .queryParam("num_pages", 2)
                                            .queryParam("date_posted", datePosted(request));
                                    if (request.country() != null && !request.country().isBlank()) {
                                        uri.queryParam("country", request.country().toLowerCase(Locale.ROOT));
                                    }
                                    if (current != null && !current.isBlank()) {
                                        uri.queryParam("cursor", current);
                                    }
                                    return uri.build();
                                })
                                .header("x-api-key", keyUsed)
                                .retrieve()
                                .body(String.class));
                    } finally {
                        API_GATE.release();
                    }
                    break;
                } catch (Exception e) {
                    if (quotaExhausted(e) && (!keyUsed.equals(currentKey()) || advanceKey())) {
                        log.warn("JSearch quota exhausted; switching to fallback API key");
                        continue;
                    }
                    // Quota/rate-limit failures must not break the other queries or sources.
                    log.warn("JSearch fetch failed: {}", e.getClass().getSimpleName());
                    return collected;
                }
            }
            List<RawJob> pageJobs = map(json);
            collected.addAll(pageJobs);
            String next = cursorOf(json);
            if (next == null || next.equals(cursor) || pageJobs.isEmpty()) {
                return collected;
            }
            cursor = next;
        }
        return collected;
    }

    /** Dedupe across queries/pages: job_id when present, else normalized title + employer. */
    private static String key(RawJob job) {
        if (job.sourceJobId() != null && !job.sourceJobId().isBlank()) {
            return "id:" + job.sourceJobId().strip().toLowerCase(Locale.ROOT);
        }
        return "title:" + normalize(job.title()) + "|" + normalize(job.company());
    }

    private static String normalize(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }

    static String datePosted(SearchRequest request) {
        int days = request.maxAgeDays();
        if (days <= 1) {
            return "today";
        }
        if (days <= 3) {
            return "3days";
        }
        if (days <= 7) {
            return "week";
        }
        if (days <= 31) {
            return "month";
        }
        return "all";
    }

    /** First generated query with the search place appended (kept for callers/tests of the single-query shape). */
    static String query(SearchRequest request) {
        List<String> generated = new QueryGenerator().generate(request);
        String what = generated.isEmpty() ? "jobs" : generated.get(0);
        return withWhere(what, request);
    }

    private static String withWhere(String query, SearchRequest request) {
        String where = where(request);
        if (where == null || where.isBlank() || query.toLowerCase(Locale.ROOT).contains(where.toLowerCase(Locale.ROOT))) {
            return query;
        }
        return query + " " + where;
    }

    private static String where(SearchRequest request) {
        return request.locations().stream()
                .filter(loc -> loc != null && !loc.isBlank() && !loc.equalsIgnoreCase("remote"))
                .findFirst()
                .orElseGet(() -> request.state() != null && !request.state().isBlank()
                        ? request.state() : request.country());
    }

    /** Next cursor from the v2 envelope ({@code data.cursor}); null for bare-array or cursor-less responses. */
    static String cursorOf(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode data = MAPPER.readTree(json).path("data");
            if (!data.isObject()) {
                return null;
            }
            String cursor = text(data, "cursor");
            return cursor == null || cursor.isBlank() ? null : cursor;
        } catch (IOException e) {
            return null;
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
            throw new UncheckedIOException("Invalid JSearch response", e);
        }
        // Direct API v2 envelope is data:{jobs:[...],cursor}; accept a bare data array too.
        JsonNode items = root.path("data");
        if (items.isObject()) {
            items = items.path("jobs");
        }
        if (!items.isArray()) {
            return List.of();
        }
        List<RawJob> jobs = new ArrayList<>();
        for (JsonNode item : items) {
            String applyUrl = text(item, "job_apply_link");
            if (applyUrl == null) {
                applyUrl = text(item, "job_google_link");
            }
            String location = text(item, "job_location");
            if (location == null) {
                location = joinNonBlank(text(item, "job_city"), text(item, "job_state"), text(item, "job_country"));
            }
            JsonNode remoteNode = item.get("job_is_remote");
            boolean remote = remoteNode != null && remoteNode.asBoolean(false) || JobSource.isRemote(location);
            jobs.add(new RawJob(id(), text(item, "job_id"), text(item, "job_title"), text(item, "employer_name"),
                    location, remote, postedAt(item), applyUrl, text(item, "job_description"),
                    employmentType(text(item, "job_employment_type")), experienceHint(item)));
        }
        return jobs;
    }

    private static String experienceHint(JsonNode item) {
        JsonNode years = item.get("required_experience_years");
        return years != null && years.isNumber() ? String.valueOf(years.asInt()) : null;
    }

    private static Instant postedAt(JsonNode item) {
        JsonNode ts = item.get("job_posted_at_timestamp");
        if (ts != null && ts.isNumber() && ts.asLong() > 0) {
            return Instant.ofEpochSecond(ts.asLong());
        }
        String value = text(item, "job_posted_at_datetime_utc");
        if (value == null) {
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

    private static String joinNonBlank(String... parts) {
        String joined = java.util.Arrays.stream(parts)
                .filter(part -> part != null && !part.isBlank())
                .collect(Collectors.joining(", "));
        return joined.isBlank() ? null : joined;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() || !value.isValueNode() ? null : value.asText();
    }
}
