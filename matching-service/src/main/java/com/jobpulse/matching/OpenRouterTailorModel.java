package com.jobpulse.matching;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * OpenRouter adapter: one single-shot JSON call with OpenRouter's server-side {@code models}
 * fallback array ({@code model} = first entry plus the full array), so a rate-limited free
 * model fails over inside the same request. Spring AI's OpenAiChatModel cannot send that
 * array, and free-model tool support is unverified, so this follows NativeGeminiTailorModel:
 * on the first call the capped gather-tool text is embedded in the prompt and the draft
 * returns as JSON. HTTP 429/503 retry with exponential backoff before giving up to the
 * agent's next provider / deterministic fallback. The RestClient carries the Authorization,
 * HTTP-Referer and X-Title default headers (set in TailorAiConfig), keeping the key out here.
 */
public class OpenRouterTailorModel implements TailorModel {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final int MAX_ATTEMPTS = 3;

    private final String name;
    private final RestClient client;
    private final List<String> models;
    // Display label only: concurrent calls share this singleton, so it may cross-report.
    private volatile String lastModel;

    public OpenRouterTailorModel(String name, RestClient client, List<String> models) {
        this.name = name;
        this.client = client;
        this.models = models == null ? List.of() : List.copyOf(models);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public boolean isAvailable() {
        return client != null && !models.isEmpty();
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
    public String complete(String system, String user, TailorTools tools) {
        String userText = user == null ? "" : user;
        // First call only, same as NativeGeminiTailorModel: embed the capped gather-tool output.
        if (tools != null && tools.iterations() == 0) {
            userText += "\n\nJOB:\n" + tools.get_job_description()
                    + "\n\nPROFILE:\n" + tools.get_candidate_profile()
                    + "\n\nSCORE BREAKDOWN:\n" + tools.get_score_breakdown();
        }
        String systemText = (system == null ? "" : system)
                + "\nNo tools are available in this call; all needed facts are in the user message."
                + " Return ONLY the JSON object matching the schema.";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", models.get(0));
        body.put("models", models);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemText),
                Map.of("role", "user", "content", userText)));
        body.put("temperature", 0.0);
        body.put("response_format", Map.of("type", "json_object"));
        body.put("max_tokens", 4096);
        for (int attempt = 0; ; attempt++) {
            try {
                String response = client.post()
                        .uri("/chat/completions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(String.class);
                String text = replyText(response);
                if (text == null || text.isBlank()) {
                    throw new IllegalStateException("OpenRouter returned no text for models " + models);
                }
                return text;
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                if (attempt + 1 >= MAX_ATTEMPTS || !(status == 429 || status == 503)) {
                    throw e;
                }
                backoff(attempt);
            }
        }
    }

    // Exponential backoff after 429/503: 500ms, 1s, 2s... The agent's deadline bounds the total run.
    private void backoff(int attempt) {
        try {
            Thread.sleep(500L << attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while backing off after a rate limit.", e);
        }
    }

    private String replyText(String response) {
        try {
            JsonNode root = MAPPER.readTree(response);
            String served = root.path("model").asText(null);
            if (served != null && !served.isBlank()) {
                lastModel = served;
            }
            return root.path("choices").path(0).path("message").path("content").asText("");
        } catch (Exception e) {
            throw new IllegalStateException("Unparseable OpenRouter response", e);
        }
    }
}
