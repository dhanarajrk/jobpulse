package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.jobpulse.common.InternalAuth;
import com.jobpulse.common.Scope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * Reads fresh jobs from Adzuna's keyed search API (spec 9.3B, developer.adzuna.com/docs/search).
 * Quota discipline matters: the free tier allows only 25 requests, so each search spends exactly
 * one — the best generated query at the maximum page size — and quota failures are never retried.
 */
public class AdzunaSource implements JobSource {

    private static final Logger log = LoggerFactory.getLogger(AdzunaSource.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int RESULTS_PER_PAGE = 50;

    private static final Set<String> COUNTRIES = Set.of(
            "gb", "us", "at", "au", "be", "br", "ca", "ch", "de", "es", "fr",
            "in", "it", "mx", "nl", "nz", "pl", "sg", "za");

    private final Resilience resilience;
    private final QueryGenerator queries;
    private final RestClient client;
    private final String appId;
    private final String appKey;

    public AdzunaSource() {
        this(System.getenv("ADZUNA_APP_ID"), System.getenv("ADZUNA_APP_KEY"));
    }

    public AdzunaSource(String appId, String appKey) {
        // ignoreQuota: a 429 must not be retried or breaker-counted — retrying a dead quota only burns it.
        this(appId, appKey, "https://api.adzuna.com", new Resilience(Duration.ofSeconds(15), true),
                new QueryGenerator());
    }

    AdzunaSource(String appId, String appKey, String baseUrl, Resilience resilience, QueryGenerator queries) {
        this.appId = appId;
        this.appKey = appKey;
        this.resilience = resilience;
        this.queries = queries;
        this.client = InternalAuth.restClient(RestClient.builder(), baseUrl);
    }

    @Override
    public String id() {
        return "adzuna";
    }

    @Override
    public boolean supports(SearchRequest request) {
        return hasKeys() && COUNTRIES.contains(country(request));
    }

    @Override
    public List<RawJob> fetch(SearchRequest request) {
        if (!supports(request)) {
            return List.of();
        }
        List<String> generated = queries.generate(request);
        if (generated.isEmpty()) {
            return List.of();
        }
        try {
            String json = resilience.call(id(), () -> search(country(request), request, generated.get(0)));
            return map(json);
        } catch (Exception e) {
            // Never log the exception or URL: the request carries app_key.
            log.warn("Adzuna search failed: {}", e.getClass().getSimpleName());
            return List.of();
        }
    }

    private String search(String country, SearchRequest request, String query) {
        String where = where(request);
        return client.get()
                .uri(uri -> {
                    var builder = uri.path("/v1/api/jobs/{country}/search/1")
                            .queryParam("app_id", appId)
                            .queryParam("app_key", appKey)
                            .queryParam("results_per_page", RESULTS_PER_PAGE)
                            .queryParam("what", query)
                            .queryParam("sort_by", "date")
                            .queryParam("max_days_old", request.maxAgeDays());
                    if (where != null) {
                        builder.queryParam("where", where)
                                .queryParam("distance", distance(request));
                    }
                    return builder.build(Map.of("country", country));
                })
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .retrieve()
                .body(String.class);
    }

    List<RawJob> map(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException("Invalid Adzuna response", e);
        }
        JsonNode items = root.path("results");
        if (!items.isArray()) {
            return List.of();
        }
        List<RawJob> jobs = new ArrayList<>();
        for (JsonNode item : items) {
            String location = text(item.path("location"), "display_name");
            jobs.add(new RawJob(id(), text(item, "id"), text(item, "title"),
                    text(item.path("company"), "display_name"), location,
                    JobSource.isRemote(location) || JobSource.isRemote(text(item, "title")),
                    postedAt(item), text(item, "redirect_url"), text(item, "description"),
                    employmentType(text(item, "contract_time"), text(item, "contract_type")), null));
        }
        return jobs;
    }

    private boolean hasKeys() {
        return appId != null && !appId.isBlank() && appKey != null && !appKey.isBlank();
    }

    private static String country(SearchRequest request) {
        return request.country() == null ? "" : request.country().toLowerCase(Locale.ROOT);
    }

    // Adzuna's `where` is a geocentre plus a radius (`distance`, default 5km — a state at 5km would
    // return almost nothing), so the scope picks both. COUNTRY sends no where: the path already scopes.
    private static String where(SearchRequest request) {
        return switch (request.scope()) {
            case COUNTRY -> null;
            case CITY -> firstLocation(request);
            case STATE -> firstNonBlank(request.state(), firstLocation(request));
        };
    }

    private static int distance(SearchRequest request) {
        return request.scope() == Scope.STATE ? 400 : 50;
    }

    private static String firstLocation(SearchRequest request) {
        return request.locations().stream()
                .filter(value -> value != null && !value.isBlank())
                .findFirst().orElse(null);
    }

    private static String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    private static Instant postedAt(JsonNode item) {
        String value = text(item, "created");
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            try {
                return OffsetDateTime.parse(value).toInstant();
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
    }

    private static String employmentType(String contractTime, String contractType) {
        if (contractTime != null) {
            return switch (contractTime.toLowerCase(Locale.ROOT)) {
                case "full_time" -> "full-time";
                case "part_time" -> "part-time";
                default -> null;
            };
        }
        if (contractType == null) {
            return null;
        }
        return switch (contractType.toLowerCase(Locale.ROOT)) {
            case "permanent" -> "permanent";
            case "contract" -> "contract";
            case "temporary" -> "temporary";
            default -> null;
        };
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
