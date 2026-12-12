package com.jobpulse.matching;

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

    @Override
    public String complete(String system, String user, TailorTools tools) {
        String content = ChatClient.create(chatModel).prompt()
                .system(system == null ? "" : system)
                .user(user == null ? "" : user)
                .tools(tools)
                .call()
                .content();
        return content == null ? "" : content;
    }
}
