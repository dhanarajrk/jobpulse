package com.jobpulse.matching;

import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Same ai.* env shape as resume-service parsing, but only supports-tools=true endpoints may tailor (spec 8/14). */
@ConfigurationProperties(prefix = "ai")
public record TailorAiProperties(boolean enabled, List<String> providers, Map<String, Provider> endpoints) {

    /** {@code models}/{@code siteUrl}/{@code appName} are OpenRouter-only extras; null/blank elsewhere. */
    public record Provider(String baseUrl, String apiKey, String model, boolean supportsTools,
            List<String> models, String siteUrl, String appName) {

        public Provider {
            models = models == null ? List.of() : List.copyOf(models);
        }
    }

    public TailorAiProperties {
        providers = providers == null ? List.of() : List.copyOf(providers);
        endpoints = endpoints == null ? Map.of() : Map.copyOf(endpoints);
    }
}
