package com.jobpulse.matching;

import java.net.http.HttpClient;
import java.time.Duration;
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
 * Builds one SpringAiTailorModel per configured provider that is enabled, has a key+model, and is verified
 * supports-tools=true. All four providers are reached through their OpenAI-compatible endpoint (docs/api.md),
 * so a single OpenAiChatModel class serves Groq/OpenRouter/Cloudflare/Gemini. No usable provider => empty
 * list => deterministic fallback, and no HTTP is attempted.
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
            log.warn("AI tailoring enabled but no supports-tools provider has a key+model; using deterministic fallback.");
        }
        return models;
    }

    private TailorModel model(String name, TailorAiProperties.Provider endpoint) {
        if (endpoint == null || isBlank(endpoint.baseUrl()) || isBlank(endpoint.apiKey()) || isBlank(endpoint.model())
                || !endpoint.supportsTools()) {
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

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
