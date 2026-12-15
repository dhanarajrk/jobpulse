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
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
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

    @Test
    void openRouterSendsFallbackModelsAndHeadersAndRetriesOn429() {
        server.stubFor(post("/chat/completions").inScenario("openrouter")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(429)).willSetStateTo("retried"));
        server.stubFor(post("/chat/completions").inScenario("openrouter")
                .whenScenarioStateIs("retried")
                .willReturn(okJson(AiTestFixtures.chatEnvelope(AiTestFixtures.profile("Router"),
                        "google/gemma-4-31b-it:free"))));
        AiProvider provider = new OpenAiCompatibleProvider("openrouter", server.baseUrl(), "or-key", "",
                List.of("vendor/a:free", "vendor/b:free", "openrouter/free"),
                "https://example.com", "JobPulse", Duration.ofSeconds(2), objectMapper, RestClient.builder());
        AiProviderChain routerChain = chain(provider);

        Profile result = routerChain.completeJson("system", "user", Profile.class);
        assertThat(routerChain.consumeLastSuccessful()).isEqualTo("openrouter (google/gemma-4-31b-it:free)");
        assertThat(routerChain.consumeLastSuccessful()).isNull();

        assertThat(result.fullName()).isEqualTo("Router");
        var requests = server.getAllServeEvents();
        assertThat(requests).hasSize(2);
        var first = requests.get(0).getRequest();
        assertThat(first.getHeader("Authorization")).isEqualTo("Bearer or-key");
        assertThat(first.getHeader("HTTP-Referer")).isEqualTo("https://example.com");
        assertThat(first.getHeader("X-Title")).isEqualTo("JobPulse");
        assertThat(first.getBodyAsString()).contains("\"model\":\"vendor/a:free\"");
        assertThat(first.getBodyAsString())
                .contains("\"models\":[\"vendor/a:free\",\"vendor/b:free\",\"openrouter/free\"]");
    }

    static final class RecordingProvider implements AiProvider {
        private final AiProvider delegate;
        private final AtomicReference<AiProviderChain> chainRef;
        private final AtomicReference<String> seen;

        RecordingProvider(AiProvider delegate, AtomicReference<AiProviderChain> chainRef,
                AtomicReference<String> seen) {
            this.delegate = delegate;
            this.chainRef = chainRef;
            this.seen = seen;
        }

        @Override
        public String name() {
            return delegate.name();
        }

        @Override
        public boolean isAvailable() {
            return delegate.isAvailable();
        }

        @Override
        public List<String> models() {
            return delegate.models();
        }

        @Override
        public String lastModel() {
            return delegate.lastModel();
        }

        @Override
        public <T> T completeJson(String systemPrompt, String userContent, Class<T> responseType) {
            seen.set(chainRef.get().currentAttempt());
            return delegate.completeJson(systemPrompt, userContent, responseType);
        }
    }

    @Test
    void currentAttemptIsVisibleDuringCallAndClearedAfter() {
        stub("first-key", 200, AiTestFixtures.profile("First"));
        AtomicReference<AiProviderChain> chainRef = new AtomicReference<>();
        AtomicReference<String> seen = new AtomicReference<>();
        AiProviderChain chain = chain(new RecordingProvider(provider("first", "first-key"), chainRef, seen));
        chainRef.set(chain);

        assertThat(chain.currentAttempt()).isNull();
        chain.completeJson("system", "user", Profile.class);

        assertThat(seen.get()).isEqualTo("first (test-model)");
        assertThat(chain.currentAttempt()).isNull();
    }

    @Test
    void currentAttemptClearedWhenChainFails() {
        stub("first-key", 500, "");
        AiProviderChain chain = chain(provider("first", "first-key"));

        assertThatThrownBy(() -> chain.completeJson("system", "user", Profile.class))
                .isInstanceOf(AiUnavailableException.class);
        assertThat(chain.currentAttempt()).isNull();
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
