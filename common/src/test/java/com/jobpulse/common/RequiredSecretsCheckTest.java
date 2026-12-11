package com.jobpulse.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class RequiredSecretsCheckTest {

    @Test
    void reportsBlankAndDevDefaultSecretsByNameOnly() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("DB_PASSWORD", "auth_user")
                .withProperty("API_KEY", "change-me-please");

        assertThat(RequiredSecretsCheckSupport.missing(env, List.of("DB_PASSWORD", "API_KEY", "ABSENT")))
                .containsExactly("DB_PASSWORD", "API_KEY", "ABSENT");
    }

    @Test
    void passesWhenSecretsAreReal() {
        MockEnvironment env = new MockEnvironment().withProperty("API_KEY", "s3cr3t-value");

        new RequiredSecretsCheck(env, "API_KEY");
    }

    @Test
    void beanFailsFastNamingTheMissingSecret() {
        assertThatThrownBy(() -> new RequiredSecretsCheck(new MockEnvironment(), "API_KEY"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("API_KEY");
    }
}
