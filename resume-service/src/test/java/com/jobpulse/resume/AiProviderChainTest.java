package com.jobpulse.resume;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class AiProviderChainTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private WireMockServer server;

    @BeforeEach
    void startServer() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop();
    }

    @Test
    void triesProvidersInConfiguredOrder() {
        stub("first-key", 200, AiTestFixtures.profile("First"));
        stub("second-key", 200, AiTestFixtures.profile("Second"));

        Profile result = chain(provider("first", "first-key"), provider("second", "second-key"))
                .completeJson("system", "user", Profile.class);

        assertThat(result.fullName()).isEqualTo("First");
        server.verify(0, postRequestedFor(urlEqualTo("/chat/completions"))
                .withHeader("Authorization", equalTo("Bearer second-key")));
    }

    @Test
    void recordsAiCallsByProviderAndOutcome() {
        stub("first-key", 429, "");
        stub("second-key", 200, AiTestFixtures.profile("Second"));
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AiProviderChain chain = new AiProviderChain(
                List.of(provider("first", "first-key"), provider("second", "second-key")),
                Duration.ofSeconds(15), Duration.ofMinutes(5), Duration.ofSeconds(2), registry);

        chain.completeJson("system", "user", Profile.class);

        assertThat(registry.find("ai_calls_total").tags("provider", "first", "outcome", "error")
                .counter().count()).isEqualTo(1.0);
        assertThat(registry.find("ai_calls_total").tags("provider", "second", "outcome", "success")
                .counter().count()).isEqualTo(1.0);
    }

    @Test
    void fallsThroughWhenProviderReturnsTooManyRequests() {
        stub("first-key", 429, "");
        stub("second-key", 200, AiTestFixtures.profile("Second"));

        Profile result = chain(provider("first", "first-key"), provider("second", "second-key"))
                .completeJson("system", "user", Profile.class);

        assertThat(result.fullName()).isEqualTo("Second");
        server.verify(1, postRequestedFor(urlEqualTo("/chat/completions"))
                .withHeader("Authorization", equalTo("Bearer first-key")));
    }

    @Test
    void retriesInvalidJsonOnceThenUsesNextProvider() {
        stub("first-key", 200, "this is not json");
        stub("second-key", 200, AiTestFixtures.profile("Second"));

        Profile result = chain(provider("first", "first-key"), provider("second", "second-key"))
                .completeJson("system", "user", Profile.class);

        assertThat(result.fullName()).isEqualTo("Second");
        server.verify(2, postRequestedFor(urlEqualTo("/chat/completions"))
                .withHeader("Authorization", equalTo("Bearer first-key")));
    }

    @Test
    void skipsProviderWithoutAKey() {
        stub("second-key", 200, AiTestFixtures.profile("Second"));

        Profile result = chain(provider("first", ""), provider("second", "second-key"))
                .completeJson("system", "user", Profile.class);

        assertThat(result.fullName()).isEqualTo("Second");
        assertThat(server.getAllServeEvents()).hasSize(1);
    }

    @Test
    void failsWhenEveryProviderFails() {
        stub("first-key", 500, "");
        stub("second-key", 200, "still not json");

        assertThatThrownBy(() -> chain(provider("first", "first-key"), provider("second", "second-key"))
                .completeJson("system", "user", Profile.class))
                .isInstanceOf(AiUnavailableException.class);
    }

    @Test
    void totalBudgetStopsASlowChain() {
        server.stubFor(post("/chat/completions")
                .withHeader("Authorization", equalTo("Bearer slow-key"))
                .willReturn(okJson(AiTestFixtures.chatEnvelope(AiTestFixtures.profile("Slow")))
                        .withFixedDelay(2000)));
        AiProviderChain chain = new AiProviderChain(List.of(provider("slow", "slow-key")),
                Duration.ofMillis(300), Duration.ofMinutes(5), Duration.ofSeconds(5));

        long start = System.nanoTime();
        assertThatThrownBy(() -> chain.completeJson("system", "user", Profile.class))
                .isInstanceOf(AiUnavailableException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1800));
    }

    @Test
    void keepsTheConfiguredBasePath() {
        server.stubFor(post(urlEqualTo("/openai/v1/chat/completions"))
                .willReturn(okJson(AiTestFixtures.chatEnvelope(AiTestFixtures.profile("Pathed")))));
        AiProvider provider = new OpenAiCompatibleProvider("pathed", server.baseUrl() + "/openai/v1",
                "key", "test-model", Duration.ofSeconds(2), objectMapper, RestClient.builder());

        Profile result = chain(provider).completeJson("system", "user", Profile.class);

        assertThat(result.fullName()).isEqualTo("Pathed");
    }

    @Test
    void parsesGeminiResponseShape() {
        server.stubFor(post(urlEqualTo("/models/gemini-test:generateContent"))
                .willReturn(okJson(AiTestFixtures.geminiEnvelope(AiTestFixtures.profile("Gemini")))));
        AiProvider provider = new GeminiProvider("gemini", server.baseUrl(), "key", "gemini-test",
                Duration.ofSeconds(2), objectMapper, RestClient.builder());

        Profile result = chain(provider).completeJson("system", "user", Profile.class);

        assertThat(result.fullName()).isEqualTo("Gemini");
    }

    private AiProvider provider(String name, String key) {
        return new OpenAiCompatibleProvider(name, server.baseUrl(), key, "test-model",
                Duration.ofSeconds(2), objectMapper, RestClient.builder());
    }

    private static AiProviderChain chain(AiProvider... providers) {
        return new AiProviderChain(List.of(providers), Duration.ofSeconds(15), Duration.ofMinutes(5),
                Duration.ofSeconds(2));
    }

    private void stub(String key, int status, String content) {
        if (status == 200) {
            server.stubFor(post("/chat/completions")
                    .withHeader("Authorization", equalTo("Bearer " + key))
                    .willReturn(okJson(AiTestFixtures.chatEnvelope(content))));
        } else {
            server.stubFor(post("/chat/completions")
                    .withHeader("Authorization", equalTo("Bearer " + key))
                    .willReturn(aResponse().withStatus(status)));
        }
    }
}
