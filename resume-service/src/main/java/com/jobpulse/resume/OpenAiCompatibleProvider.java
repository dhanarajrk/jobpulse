package com.jobpulse.resume;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Groq, OpenRouter and Cloudflare Workers AI share the OpenAI chat-completions shape, so one
 * class serves all three. The name, base URL, key and model come from configuration.
 * OpenRouter extras are opt-in via the extended constructor: a {@code models} fallback list
 * (sent as {@code model} = first entry plus the full {@code models} array, so OpenRouter fails
 * over server-side), {@code HTTP-Referer}/{@code X-Title} headers, and backoff retries on
 * HTTP 429/503. Single-model providers keep the old one-shot behaviour.
 */
public class OpenAiCompatibleProvider implements AiProvider {

    private static final int MAX_RATE_LIMIT_ATTEMPTS = 3;

    private final String name;
    private final String apiKey;
    private final List<String> models;
    private final boolean fallbackModels;
    private final String siteUrl;
    private final String appName;
    private final RestClient client;
    private final ObjectMapper mapper;
    // Display label only: concurrent calls share this singleton, so it may cross-report.
    private volatile String lastModel;

    public OpenAiCompatibleProvider(
            String name,
            String baseUrl,
            String apiKey,
            String model,
            Duration timeout,
            ObjectMapper objectMapper,
            RestClient.Builder builder) {
        this(name, baseUrl, apiKey, model, List.of(), null, null, timeout, objectMapper, builder);
    }

    public OpenAiCompatibleProvider(
            String name,
            String baseUrl,
            String apiKey,
            String model,
            List<String> fallbackModels,
            String siteUrl,
            String appName,
            Duration timeout,
            ObjectMapper objectMapper,
            RestClient.Builder builder) {
        this.name = name;
        this.apiKey = apiKey == null ? "" : apiKey;
        LinkedHashSet<String> effective = new LinkedHashSet<>();
        if (model != null && !model.isBlank()) {
            effective.add(model.strip());
        }
        if (fallbackModels != null) {
            fallbackModels.stream().filter(m -> m != null && !m.isBlank()).map(String::strip).forEach(effective::add);
        }
        this.models = List.copyOf(effective);
        this.fallbackModels = fallbackModels != null && !fallbackModels.isEmpty();
        this.siteUrl = siteUrl == null ? "" : siteUrl.strip();
        this.appName = appName == null ? "" : appName.strip();
        this.client = AiHttp.client(builder, baseUrl, timeout);
        this.mapper = AiJson.mapper(objectMapper);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public boolean isAvailable() {
        return !apiKey.isBlank() && !models.isEmpty();
    }

    @Override
    public List<String> models() {
        return models;
    }

    @Override
    public String lastModel() {
        return lastModel;
    }

    @Override
    public <T> T completeJson(String systemPrompt, String userContent, Class<T> responseType) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", models.get(0));
        if (fallbackModels) {
            body.put("models", models);
            // Free reasoning models can spend the whole reply on reasoning tokens; cap high so the JSON fits.
            body.put("max_tokens", 4096);
        }
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userContent)));
        body.put("temperature", 0);
        body.put("response_format", Map.of("type", "json_object"));
        int maxAttempts = fallbackModels ? MAX_RATE_LIMIT_ATTEMPTS : 1;
        for (int attempt = 0; ; attempt++) {
            try {
                var request = client.post()
                        .uri("/chat/completions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                        .contentType(MediaType.APPLICATION_JSON);
                if (!siteUrl.isBlank()) {
                    request = request.header("HTTP-Referer", siteUrl);
                }
                if (!appName.isBlank()) {
                    request = request.header("X-Title", appName);
                }
                String response = request.body(body).retrieve().body(String.class);
                return AiJson.parse(content(response), responseType, mapper);
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                if (attempt + 1 >= maxAttempts || !(status == 429 || status == 503)) {
                    throw new AiHttpException(name, status);
                }
                backoff(attempt);
            }
        }
    }

    // Exponential backoff after 429/503: 500ms, 1s, 2s... Bounded by the chain's time limiter above us.
    private void backoff(int attempt) {
        try {
            Thread.sleep(500L << attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiUnavailableException("Interrupted while backing off after a rate limit.", e);
        }
    }

    private String content(String response) {
        try {
            JsonNode root = mapper.readTree(response);
            String served = root.path("model").asText(null);
            if (served != null && !served.isBlank()) {
                lastModel = served;
            }
            return root.path("choices").path(0).path("message").path("content").asText("");
        } catch (Exception e) {
            throw new InvalidAiResponseException("The provider answered with an unexpected envelope.");
        }
    }
}
