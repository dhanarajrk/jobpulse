package com.jobpulse.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Auth settings from environment variables only (see docs/auth.md). */
@ConfigurationProperties("jobpulse.auth")
public record AuthProperties(
        String issuer,
        String audience,
        String appBaseUrl,
        String privateKeyPath,
        String publicKeyPath,
        String cookieDomain,
        String googleClientId,
        String googleClientSecret) {
}
