package com.jobpulse.resume;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.client.RestClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Wires the provider chain from configuration. No key means no provider, and no HTTP. */
@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Bean
    AiProviderChain aiProviderChain(AiProperties properties, ObjectMapper objectMapper,
            RestClient.Builder builder, ObjectProvider<MeterRegistry> metersProvider) {
        MeterRegistry meters = metersProvider.getIfAvailable();
        if (!properties.enabled()) {
            return new AiProviderChain(List.of(), properties.chainBudget(), properties.cooldown(),
                    properties.providerTimeout(), meters);
        }
        List<AiProvider> providers = properties.providers().stream()
                .map(name -> provider(name, properties.endpoints().get(name), properties.providerTimeout(),
                        objectMapper, builder))
                .filter(Objects::nonNull)
                .filter(AiProvider::isAvailable)
                .toList();
        if (providers.isEmpty()) {
            log.warn("AI parsing is enabled but no provider has a key; using the rule-based parser.");
        }
        return new AiProviderChain(providers, properties.chainBudget(), properties.cooldown(),
                properties.providerTimeout(), meters);
    }

    private AiProvider provider(String name, AiProperties.Provider endpoint, Duration timeout,
            ObjectMapper objectMapper, RestClient.Builder builder) {
        if (endpoint == null || isBlank(endpoint.baseUrl())) {
            return null;
        }
        if ("gemini".equalsIgnoreCase(name)) {
            return new GeminiProvider(name, endpoint.baseUrl(), endpoint.apiKey(), endpoint.model(), timeout,
                    objectMapper, builder);
        }
        return new OpenAiCompatibleProvider(name, endpoint.baseUrl(), endpoint.apiKey(), endpoint.model(),
                endpoint.models(), endpoint.siteUrl(), endpoint.appName(), timeout, objectMapper, builder);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
