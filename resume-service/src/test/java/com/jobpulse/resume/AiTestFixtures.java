package com.jobpulse.resume;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON payloads for WireMock: an OpenAI envelope around a profile. */
final class AiTestFixtures {

    static final ObjectMapper MAPPER = new ObjectMapper();

    private AiTestFixtures() {
    }

    static String profile(String fullName) {
        return profile(fullName, "IN", "Karnataka", List.of("Bengaluru"));
    }

    static String profile(String fullName, String country, String state, List<String> preferred) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("fullName", fullName);
        profile.put("headline", "Java Developer");
        profile.put("totalExperienceMonths", 12);
        profile.put("isFresher", false);
        profile.put("targetTitles", List.of("Java Developer"));
        profile.put("skills", List.of(Map.of(
                "name", "Java",
                "category", "language",
                "level", "intermediate",
                "evidence", "Java")));
        profile.put("education", List.of());
        profile.put("projects", List.of());
        profile.put("workHistory", List.of());
        profile.put("country", country);
        profile.put("state", state);
        profile.put("preferredLocations", preferred);
        profile.put("searchKeywords", List.of("java"));
        return json(profile);
    }

    static String chatEnvelope(String content) {
        return json(Map.of("choices", List.of(Map.of("message", Map.of("content", content)))));
    }

    static String chatEnvelope(String content, String model) {
        return json(Map.of("model", model, "choices", List.of(Map.of("message", Map.of("content", content)))));
    }

    static String geminiEnvelope(String content) {
        return json(Map.of("candidates", List.of(Map.of(
                "content", Map.of("parts", List.of(Map.of("text", content)))))));
    }

    static String json(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }
}
