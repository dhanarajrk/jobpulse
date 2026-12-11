package com.jobpulse.common;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.springframework.core.env.Environment;

/** Shared logic for {@link RequiredSecretsCheck}; the gateway (reactive, own scan root) reuses it. */
public final class RequiredSecretsCheckSupport {

    private static final Set<String> DEV_DEFAULTS = Set.of(
            "auth_user", "resume_user", "notify_user", "redis", "postgres",
            "missing-google-client-id", "missing-google-client-secret");

    private RequiredSecretsCheckSupport() {
    }

    public static List<String> parse(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public static List<String> missing(Environment environment, List<String> names) {
        return names.stream().filter(name -> {
            String value = environment.getProperty(name);
            return value == null || value.isBlank() || DEV_DEFAULTS.contains(value)
                    || value.contains("change-me") || value.contains("dev-password");
        }).toList();
    }
}
