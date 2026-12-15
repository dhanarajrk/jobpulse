package com.jobpulse.matching;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.jobpulse.common.dto.ScoreBreakdownDto;
import com.jobpulse.common.dto.TailorRequestDto;
import com.jobpulse.common.skills.SkillCatalog;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** OpenRouter adapter: models fallback array on the wire, gather-tool text embedded, 429 retry. */
class OpenRouterTailorModelTest {

    private static final List<String> MODELS = List.of(
            "nvidia/nemotron-3-ultra-550b-a55b:free", "google/gemma-4-31b-it:free", "openrouter/free");
    private static final String ENVELOPE =
            "{\"choices\":[{\"message\":{\"content\":\"{\\\"rating\\\":5}\"}}]}";
    private static final String ENVELOPE_WITH_MODEL =
            "{\"model\":\"google/gemma-4-31b-it:free\",\"choices\":[{\"message\":{\"content\":\"{\\\"rating\\\":5}\"}}]}";

    private TailorTools tools() {
        var request = new TailorRequestDto(KeywordMatcherTest.profile(),
                KeywordMatcherTest.job("Java Spring Boot role"),
                new ScoreBreakdownDto(60, 0, 0, 0, 0, 0, List.of("Java"), List.of("Kubernetes")));
        return new TailorTools(request, List.of("Java", "Spring Boot"),
                new KeywordMatcher(new SkillCatalog(new JsonMapper())));
    }

    private RestClient.Builder builder() {
        return RestClient.builder()
                .baseUrl("https://openrouter.ai/api/v1")
                .defaultHeader("Authorization", "Bearer test-key")
                .defaultHeader("HTTP-Referer", "https://example.com")
                .defaultHeader("X-Title", "JobPulse");
    }

    @Test
    void sendsFallbackModelsAndHeadersAndReturnsContent() {
        RestClient.Builder builder = builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://openrouter.ai/api/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(header("HTTP-Referer", "https://example.com"))
                .andExpect(header("X-Title", "JobPulse"))
                .andExpect(content().string(Matchers.containsString("\"models\"")))
                .andExpect(content().string(Matchers.containsString("nvidia/nemotron-3-ultra-550b-a55b:free")))
                .andExpect(content().string(Matchers.containsString("openrouter/free")))
                .andExpect(content().string(Matchers.containsString("Spring Boot")))
                .andRespond(withSuccess(ENVELOPE_WITH_MODEL, MediaType.APPLICATION_JSON));
        var model = new OpenRouterTailorModel("openrouter", builder.build(), MODELS);

        String reply = model.complete("system rules", "Tailor for this job: Java Developer", tools());

        assertEquals("{\"rating\":5}", reply);
        assertEquals(MODELS, model.models());
        assertEquals("google/gemma-4-31b-it:free", model.lastModel());
        server.verify();
    }

    @Test
    void retriesOn429ThenSucceeds() {
        RestClient.Builder builder = builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(Matchers.containsString("/chat/completions")))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(Matchers.containsString("/chat/completions")))
                .andRespond(withSuccess(ENVELOPE, MediaType.APPLICATION_JSON));
        var model = new OpenRouterTailorModel("openrouter", builder.build(), MODELS);

        String reply = model.complete("system rules", "Tailor for this job: Java Developer", tools());

        assertEquals("{\"rating\":5}", reply);
        server.verify();
    }

    @Test
    void configBuildsOpenRouterModelFromFallbackListWithoutSingleModel() {
        var endpoint = new TailorAiProperties.Provider("https://openrouter.ai/api/v1", "test-key", "",
                false, MODELS, "https://example.com", "JobPulse");
        var properties = new TailorAiProperties(true, List.of("openrouter"), Map.of("openrouter", endpoint));

        List<TailorModel> models = new TailorAiConfig().tailorModels(properties);

        assertEquals(1, models.size());
        assertEquals("openrouter", models.get(0).name());
        assertTrue(models.get(0).isAvailable());
        assertTrue(models.get(0) instanceof OpenRouterTailorModel);
    }
}
