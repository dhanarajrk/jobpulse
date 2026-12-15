package com.jobpulse.resume;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Google AI Studio (Gemini API), which uses its own request and response shape. */
public class GeminiProvider implements AiProvider {

    private static final String KEY_HEADER = "x-goog-api-key";

    private final String name;
    private final String apiKey;
    private final String model;
    private final RestClient client;
    private final ObjectMapper mapper;
    // Display label only: concurrent calls share this singleton, so it may cross-report.
    private volatile String lastModel;

    public GeminiProvider(
            String name,
            String baseUrl,
            String apiKey,
            String model,
            Duration timeout,
            ObjectMapper objectMapper,
            RestClient.Builder builder) {
        this.name = name;
        this.apiKey = apiKey == null ? "" : apiKey;
        this.model = model == null ? "" : model;
        this.client = AiHttp.client(builder, baseUrl, timeout);
        this.mapper = AiJson.mapper(objectMapper);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public boolean isAvailable() {
        return !apiKey.isBlank() && !model.isBlank();
    }

    @Override
    public List<String> models() {
        return model.isBlank() ? List.of() : List.of(model);
    }

    @Override
    public String lastModel() {
        return lastModel;
    }

    @Override
    public <T> T completeJson(String systemPrompt, String userContent, Class<T> responseType) {
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", userContent)))),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "temperature", 0));
        String response;
        try {
            response = client.post()
                    .uri("/models/{model}:generateContent", model)
                    .header(KEY_HEADER, apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            throw new AiHttpException(name, e.getStatusCode().value());
        }
        return AiJson.parse(content(response), responseType, mapper);
    }

    private String content(String response) {
        try {
            JsonNode root = mapper.readTree(response);
            String served = root.path("modelVersion").asText(null);
            if (served != null && !served.isBlank()) {
                lastModel = served;
            }
            StringBuilder text = new StringBuilder();
            for (JsonNode part : root.path("candidates").path(0).path("content").path("parts")) {
                text.append(part.path("text").asText(""));
            }
            return text.toString();
        } catch (Exception e) {
            throw new InvalidAiResponseException("The provider answered with an unexpected envelope.");
        }
    }
}
