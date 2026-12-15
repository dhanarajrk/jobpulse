package com.jobpulse.matching;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.jobpulse.common.dto.ScoreBreakdownDto;
import com.jobpulse.common.dto.TailorRequestDto;
import com.jobpulse.common.skills.SkillCatalog;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Native Gemini adapter: single-shot schema call, gather-tool text embedded, failures throw. */
class NativeGeminiTailorModelTest {

    private TailorTools tools() {
        var request = new TailorRequestDto(KeywordMatcherTest.profile(),
                KeywordMatcherTest.job("Java Spring Boot role"),
                new ScoreBreakdownDto(60, 0, 0, 0, 0, 0, List.of("Java"), List.of("Kubernetes")));
        return new TailorTools(request, List.of("Java", "Spring Boot"),
                new KeywordMatcher(new SkillCatalog(new JsonMapper())));
    }

    private RestClient.Builder builder() {
        return RestClient.builder()
                .baseUrl("https://generativelanguage.googleapis.com/v1beta")
                .defaultHeader("x-goog-api-key", "test-key");
    }

    @Test
    void embedsGatheredToolTextAndReturnsCandidateText() {
        RestClient.Builder builder = builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(
                        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(content().string(Matchers.containsString("responseSchema")))
                .andExpect(content().string(Matchers.containsString("Spring Boot")))
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"{\\\"rating\\\":5}\"}]}}]}",
                        MediaType.APPLICATION_JSON));
        var model = new NativeGeminiTailorModel("gemini-lite", builder.build(), "gemini-3.5-flash-lite");
        TailorTools tools = tools();

        String reply = model.complete("system rules", "Tailor for this job: Java Developer", tools);

        assertEquals("{\"rating\":5}", reply);
        assertTrue(tools.trace().stream().anyMatch(t -> t.tool().equals("get_candidate_profile")),
                tools.trace().toString());
        assertEquals(3, tools.iterations());
        server.verify();
    }

    @Test
    void httpErrorPropagatesSoAgentFallsThrough() {
        RestClient.Builder builder = builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(Matchers.containsString("/models/gemini-3.5-flash-lite:generateContent")))
                .andRespond(withServerError());
        var model = new NativeGeminiTailorModel("gemini-lite", builder.build(), "gemini-3.5-flash-lite");

        assertThrows(RuntimeException.class,
                () -> model.complete("system rules", "Tailor for this job: Java Developer", tools()));
    }
}
