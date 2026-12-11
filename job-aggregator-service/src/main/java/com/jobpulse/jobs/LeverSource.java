package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.jobpulse.common.InternalAuth;
import org.springframework.web.client.RestClient;

/** Reads jobs from public Lever postings (spec 9.3). */
public class LeverSource implements JobSource {

    private static final ObjectMapper MAPPER = new ObjectMapper();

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
        List<RawJob> jobs = new ArrayList<>();
        for (String slug : companies.slugs(id())) {
            try {
                String json = resilience.call(id(), () -> client.get()
                        .uri("/v0/postings/{slug}?mode=json", slug)
                        .retrieve()
                        .body(String.class));
                jobs.addAll(map(json));
            } catch (Exception e) {
                // One bad site must not stop the others.
            }
        }
        return jobs;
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
