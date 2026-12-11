package com.jobpulse.resume;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuration for the optional AI parser (section 8 and section 19). */
@ConfigurationProperties(prefix = "ai")
public record AiProperties(
        boolean enabled,
        List<String> providers,
        Duration chainBudget,
        Duration providerTimeout,
        Duration cooldown,
        Map<String, Provider> endpoints) {

    public record Provider(String baseUrl, String apiKey, String model, boolean supportsTools) {
    }

    public AiProperties {
        providers = providers == null ? List.of() : List.copyOf(providers);
        chainBudget = chainBudget == null ? Duration.ofSeconds(15) : chainBudget;
        providerTimeout = providerTimeout == null ? Duration.ofSeconds(10) : providerTimeout;
        cooldown = cooldown == null ? Duration.ofMinutes(5) : cooldown;
        endpoints = endpoints == null ? Map.of() : Map.copyOf(endpoints);
    }
}
