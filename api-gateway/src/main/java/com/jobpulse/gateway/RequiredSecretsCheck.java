package com.jobpulse.gateway;

import com.jobpulse.common.RequiredSecretsCheckSupport;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Gateway is not scanned from {@code com.jobpulse.common}; reuse the same prod check. */
@Component
@Profile("prod")
public class RequiredSecretsCheck {

    public RequiredSecretsCheck(Environment environment,
            @Value("${jobpulse.required-secrets:REDIS_PASSWORD}") String requiredCsv) {
        List<String> missing = RequiredSecretsCheckSupport.missing(
                environment, RequiredSecretsCheckSupport.parse(requiredCsv));
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Missing required secret(s) (set them in .env): " + String.join(", ", missing));
        }
    }
}
