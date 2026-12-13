package com.jobpulse.matching;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;

/** Spring AI 1.1 adapter: ChatClient runs the model's tool calls internally (ToolCallingManager in 1.x). */
public class SpringAiTailorModel implements TailorModel {

    private final String name;
    private final ChatModel chatModel;

    public SpringAiTailorModel(String name, ChatModel chatModel) {
        this.name = name;
        this.chatModel = chatModel;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public boolean isAvailable() {
        return chatModel != null;
    }

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Override
    public String complete(String system, String user, TailorTools tools) {
        try {
            String content = ChatClient.create(chatModel).prompt()
                    .system(system == null ? "" : system)
                    .user(user == null ? "" : user)
                    .tools(tools)
                    .call()
                    .content();
            return content == null ? "" : content;
        } catch (RuntimeException e) {
            String extracted = extractJsonToolArguments(e);
            if (extracted != null) {
                return extracted;
            }
            throw e;
        }
    }

    // Groq rejects a final answer emitted as a tool call named "json" (tool_use_failed); the draft is
    // inside failed_generation.function.arguments. Recover it instead of failing the whole tailor run.
    static String extractJsonToolArguments(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            String message = current.getMessage();
            if (message == null || !message.contains("tool_use_failed")
                    || !message.contains("failed_generation")) {
                continue;
            }
            String arguments = argumentsFromFailedGeneration(message);
            if (arguments != null) {
                return arguments;
            }
        }
        return null;
    }

    private static String argumentsFromFailedGeneration(String message) {
        try {
            int start = message.indexOf('{');
            int end = message.lastIndexOf('}');
            if (start < 0 || end <= start) {
                return null;
            }
            JsonNode generation = MAPPER.readTree(message.substring(start, end + 1))
                    .path("error").path("failed_generation");
            if (!generation.isTextual()) {
                return null;
            }
            JsonNode call = MAPPER.readTree(generation.asText());
            if (!"json".equalsIgnoreCase(call.path("function").path("name").asText())) {
                return null;
            }
            String arguments = call.path("function").path("arguments").asText(null);
            return arguments == null || arguments.isBlank() ? null : arguments;
        } catch (Exception e) {
            return null;
        }
    }
}
