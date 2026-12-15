package com.jobpulse.matching;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * Native Gemini generateContent adapter: one single-shot structured-JSON call, no tool calls.
 * Gemini tool calls via the OpenAI-compatible endpoint fail (thought_signature is not preserved
 * by the client, verified live), so Gemini providers use this path instead: on the first call the
 * capped gather-tool text is embedded in the prompt, and the draft returns as schema-validated JSON.
 * Failures throw RuntimeException like the Spring AI adapter, so the agent moves to the next
 * provider or the deterministic fallback. The RestClient must carry the x-goog-api-key default
 * header (set in TailorAiConfig), keeping the key out of this class.
 */
public class NativeGeminiTailorModel implements TailorModel {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    // Mirrors TailorDraftJson; only the fields the agent cannot work without are required.
    private static final JsonNode SCHEMA = schema();

    private final String name;
    private final RestClient client;
    private final String model;
    // Display label only: concurrent calls share this singleton, so it may cross-report.
    private volatile String lastModel;

    public NativeGeminiTailorModel(String name, RestClient client, String model) {
        this.name = name;
        this.client = client;
        this.model = model;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public boolean isAvailable() {
        return client != null && model != null && !model.isBlank();
    }

    @Override
    public List<String> models() {
        return model == null || model.isBlank() ? List.of() : List.of(model);
    }

    @Override
    public String lastModel() {
        return lastModel;
    }

    @Override
    public String complete(String system, String user, TailorTools tools) {
        String userText = user == null ? "" : user;
        // First call only: embed the capped gather-tool output (later calls are revisions whose
        // user text already carries the draft and keyword lists). iterations()==0 also keeps the
        // tool-iteration cap intact for the trace shown to the user.
        if (tools != null && tools.iterations() == 0) {
            userText += "\n\nJOB:\n" + tools.get_job_description()
                    + "\n\nPROFILE:\n" + tools.get_candidate_profile()
                    + "\n\nSCORE BREAKDOWN:\n" + tools.get_score_breakdown();
        }
        String systemText = (system == null ? "" : system)
                + "\nNo tools are available in this call; all needed facts are in the user message."
                + " Return ONLY the JSON object matching the schema.";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemText))));
        body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", userText)))));
        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", SCHEMA);
        generationConfig.put("temperature", 0.0);
        generationConfig.put("maxOutputTokens", 4096);
        body.put("generationConfig", generationConfig);
        String response = client.post()
                .uri("/models/{model}:generateContent", model)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
        String text = replyText(response);
        if (text == null || text.isBlank()) {
            throw new IllegalStateException("Native Gemini returned no text for model " + model);
        }
        return text;
    }

    private String replyText(String response) {
        try {
            JsonNode root = MAPPER.readTree(response);
            String served = root.path("modelVersion").asText(null);
            if (served != null && !served.isBlank()) {
                lastModel = served;
            }
            JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
            StringBuilder text = new StringBuilder();
            parts.forEach(part -> text.append(part.path("text").asText("")));
            return text.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Unparseable Native Gemini response", e);
        }
    }

    private static JsonNode schema() {
        String json = """
                {"type":"OBJECT","properties":{
                  "rating":{"type":"NUMBER"},
                  "strengths":{"type":"ARRAY","items":{"type":"STRING"}},
                  "gaps":{"type":"ARRAY","items":{"type":"STRING"}},
                  "resume":{"type":"OBJECT","properties":{
                    "headline":{"type":"STRING"},
                    "summary":{"type":"STRING"},
                    "skills":{"type":"ARRAY","items":{"type":"OBJECT",
                      "properties":{"group":{"type":"STRING"},"items":{"type":"ARRAY","items":{"type":"STRING"}}},
                      "required":["group","items"]}},
                    "experience":{"type":"ARRAY","items":{"type":"OBJECT",
                      "properties":{"title":{"type":"STRING"},"company":{"type":"STRING"},"start":{"type":"STRING"},
                        "end":{"type":"STRING"},"bullets":{"type":"ARRAY","items":{"type":"STRING"}}},
                      "required":["title","company","bullets"]}},
                    "projects":{"type":"ARRAY","items":{"type":"OBJECT",
                      "properties":{"name":{"type":"STRING"},"techStack":{"type":"ARRAY","items":{"type":"STRING"}},
                        "bullets":{"type":"ARRAY","items":{"type":"STRING"}},"dates":{"type":"STRING"},
                        "links":{"type":"ARRAY","items":{"type":"STRING"}}},
                      "required":["name","bullets"]}},
                    "education":{"type":"ARRAY","items":{"type":"OBJECT",
                      "properties":{"degree":{"type":"STRING"},"institution":{"type":"STRING"},
                        "startYear":{"type":"INTEGER"},"endYear":{"type":"INTEGER"}},
                      "required":["degree","institution"]}}
                  },"required":["headline","summary"]}
                },"required":["rating","resume"]}
                """;
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException("Invalid built-in Gemini schema", e);
        }
    }
}
