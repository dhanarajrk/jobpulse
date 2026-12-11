package com.jobpulse.common;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Prod-only fail-fast (spec 22): startup refuses to run when a required secret is
 * blank or still a known dev default. Only secret names are reported, never values.
 * Inactive outside the {@code prod} profile, so dev/tests keep working with defaults.
 */
@Component
@Profile("prod")
public class RequiredSecretsCheck {

    public RequiredSecretsCheck(Environment environment,
            @Value("${jobpulse.required-secrets:INTERNAL_API_KEY}") String requiredCsv) {
        List<String> missing = RequiredSecretsCheckSupport.missing(
                environment, RequiredSecretsCheckSupport.parse(requiredCsv));
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Missing required secret(s) (set them in .env): " + String.join(", ", missing));
        }
    }
}
