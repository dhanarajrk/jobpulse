package com.jobpulse.resume;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Groq, OpenRouter and Cloudflare Workers AI share the OpenAI chat-completions shape, so one
 * class serves all three. The name, base URL, key and model come from configuration.
 */
public class OpenAiCompatibleProvider implements AiProvider {

    private final String name;
    private final String apiKey;
    private final String model;
    private final RestClient client;
    private final ObjectMapper mapper;

    public OpenAiCompatibleProvider(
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
    public <T> T completeJson(String systemPrompt, String userContent, Class<T> responseType) {
        Map<String, Object> body = Map.of(
                "model", model,
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userContent)),
                "temperature", 0,
                "response_format", Map.of("type", "json_object"));
        String response;
        try {
            response = client.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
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
            return root.path("choices").path(0).path("message").path("content").asText("");
        } catch (Exception e) {
            throw new InvalidAiResponseException("The provider answered with an unexpected envelope.");
        }
    }
}
