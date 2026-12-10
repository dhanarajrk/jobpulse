package com.jobpulse.resume;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Shared JSON handling for the providers: envelope-safe mapper and fence-tolerant parsing. */
final class AiJson {

    private AiJson() {
    }

    static ObjectMapper mapper(ObjectMapper base) {
        return base.copy().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    static <T> T parse(String content, Class<T> type, ObjectMapper mapper) {
        if (content == null || content.isBlank()) {
            throw new InvalidAiResponseException("The provider returned an empty answer.");
        }
        String json = content.strip();
        if (json.startsWith("```")) {
            int firstLine = json.indexOf('\n');
            json = firstLine < 0 ? json : json.substring(firstLine + 1);
            if (json.endsWith("```")) {
                json = json.substring(0, json.length() - 3);
            }
            json = json.strip();
        }
        try {
            return mapper.readValue(json, type);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new InvalidAiResponseException("The provider did not return a valid profile.");
        }
    }
}
