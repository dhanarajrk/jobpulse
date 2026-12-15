package com.jobpulse.matching;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Builds one TailorModel per configured provider with a key+model. Gemini endpoints on the native
 * Google host use NativeGeminiTailorModel (single-shot structured JSON; the OpenAI-compatible path
 * cannot round-trip Gemini tool calls). OpenRouter uses OpenRouterTailorModel (single-shot JSON with
 * the server-side {@code models} fallback array, which Spring AI cannot send). Every other provider
 * goes through its OpenAI-compatible endpoint via OpenAiChatModel and must be verified
 * supports-tools=true. No usable provider => empty list => deterministic fallback, no HTTP attempted.
 */
@Configuration
@EnableConfigurationProperties(TailorAiProperties.class)
public class TailorAiConfig {

    private static final Logger log = LoggerFactory.getLogger(TailorAiConfig.class);

    @Bean
    List<TailorModel> tailorModels(TailorAiProperties properties) {
        if (!properties.enabled()) {
            return List.of();
        }
        List<TailorModel> models = properties.providers().stream()
                .map(name -> model(name, properties.endpoints().get(name)))
                .filter(Objects::nonNull)
                .toList();
        if (models.isEmpty()) {
            log.warn("AI tailoring enabled but no usable provider has a key+model; using deterministic fallback.");
        }
        return models;
    }

    private TailorModel model(String name, TailorAiProperties.Provider endpoint) {
        if (endpoint == null || isBlank(endpoint.baseUrl()) || isBlank(endpoint.apiKey())) {
            return null;
        }
        // OpenRouter: key plus a non-empty effective model list (single model prepended when set).
        // It does not go through Spring AI and needs no supports-tools flag (single-shot JSON).
        if ("openrouter".equalsIgnoreCase(name)) {
            List<String> models = effectiveModels(endpoint);
            return models.isEmpty() ? null : openRouterModel(name, endpoint, models);
        }
        if (isBlank(endpoint.model())) {
            return null;
        }
        // Native Google host: single-shot structured generation, no tool calls (see NativeGeminiTailorModel).
        if (endpoint.baseUrl().contains("generativelanguage.googleapis.com")) {
            return nativeModel(name, endpoint);
        }
        if (!endpoint.supportsTools()) {
            return null;
        }
        // Hard 3s connect / 12s read so one hung provider call cannot burn the agent's whole 30s budget.
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(12));
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(endpoint.baseUrl().strip())
                .apiKey(endpoint.apiKey().strip())
                .completionsPath("/chat/completions")
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .build();
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model(endpoint.model().strip())
                        .temperature(0.0)
                        .build())
                .build();
        return new SpringAiTailorModel(name, chatModel);
    }

    private TailorModel openRouterModel(String name, TailorAiProperties.Provider endpoint, List<String> models) {
        // Free OpenRouter models are slow: allow a long read. The agent deadline still bounds the total run.
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(45));
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(endpoint.baseUrl().strip())
                .requestFactory(requestFactory)
                .defaultHeader("Authorization", "Bearer " + endpoint.apiKey().strip());
        if (!isBlank(endpoint.siteUrl())) {
            builder = builder.defaultHeader("HTTP-Referer", endpoint.siteUrl().strip());
        }
        if (!isBlank(endpoint.appName())) {
            builder = builder.defaultHeader("X-Title", endpoint.appName().strip());
        }
        return new OpenRouterTailorModel(name, builder.build(), models);
    }

    private static List<String> effectiveModels(TailorAiProperties.Provider endpoint) {
        LinkedHashSet<String> models = new LinkedHashSet<>();
        if (!isBlank(endpoint.model())) {
            models.add(endpoint.model().strip());
        }
        endpoint.models().stream().filter(m -> !isBlank(m)).map(String::strip).forEach(models::add);
        return List.copyOf(models);
    }

    private TailorModel nativeModel(String name, TailorAiProperties.Provider endpoint) {
        // Longer read than the tool path: one call carries the whole prompt and returns the whole
        // draft. The agent's deadline (Future.get) still bounds the total run.
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(20));
        RestClient client = RestClient.builder()
                .baseUrl(endpoint.baseUrl().strip())
                .requestFactory(requestFactory)
                .defaultHeader("x-goog-api-key", endpoint.apiKey().strip())
                .build();
        return new NativeGeminiTailorModel(name, client, endpoint.model().strip());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
