package com.jobpulse.notify;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Digest settings from environment variables only; env names are listed in .env.example. */
@ConfigurationProperties("jobpulse.notify")
public record NotifyProperties(
        String appBaseUrl,
        String from,
        int minScore,
        String signingKey) {
}
