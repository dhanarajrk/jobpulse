package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import com.jobpulse.common.InternalAuth;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/** Reads fresh jobs from Adzuna's keyed search API (spec 9.3B). */
public class AdzunaSource implements JobSource {

    private static final ObjectMapper MAPPER = new ObjectMapper();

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
        this(appId, appKey, "https://api.adzuna.com", new Resilience(), new QueryGenerator());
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
        String country = country(request);
        String where = location(request);
        List<RawJob> jobs = new ArrayList<>();
        for (String query : queries.generate(request)) {
            try {
                String json = resilience.call(id(), () -> search(country, where, query, request.maxAgeDays()));
                jobs.addAll(map(json));
            } catch (Exception e) {
                // One failed query must not drop the results of the others.
            }
        }
        return jobs;
    }

    private String search(String country, String where, String query, int maxAgeDays) {
        return client.get()
                .uri(uri -> uri.path("/v1/api/jobs/{country}/search/1")
                        .queryParam("app_id", appId)
                        .queryParam("app_key", appKey)
                        .queryParam("results_per_page", 20)
                        .queryParam("what", query)
                        .queryParam("sort_by", "date")
                        .queryParam("max_days_old", maxAgeDays)
                        .queryParamIfPresent("where", Optional.ofNullable(where))
                        .build(Map.of("country", country)))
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
                    employmentType(text(item, "contract_type")), null));
        }
        return jobs;
    }

    private boolean hasKeys() {
        return appId != null && !appId.isBlank() && appKey != null && !appKey.isBlank();
    }

    private static String country(SearchRequest request) {
        return request.country() == null ? "in" : request.country().toLowerCase(Locale.ROOT);
    }

    private static String location(SearchRequest request) {
        if (request.state() != null && !request.state().isBlank()) {
            return request.state();
        }
        return request.locations().stream()
                .filter(value -> value != null && !value.isBlank())
                .findFirst().orElse(null);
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

    private static String employmentType(String contract) {
        if (contract == null) {
            return null;
        }
        return switch (contract.toLowerCase(Locale.ROOT)) {
            case "permanent" -> "full-time";
            case "contract" -> "contract";
            default -> null;
        };
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
