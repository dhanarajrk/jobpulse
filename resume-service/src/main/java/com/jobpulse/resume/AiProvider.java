package com.jobpulse.resume;

import java.util.List;

/** One optional LLM provider. Implementations are tried in {@link AiProviderChain} order. */
public interface AiProvider {

    String name();

    /** False when no key is configured or the provider itself knows it is unavailable. */
    boolean isAvailable();

    /** Configured model ids in try order (empty when the provider does not expose them). */
    default List<String> models() {
        return List.of();
    }

    /** Model that actually answered the last call, when the provider reported it; else null. */
    default String lastModel() {
        return null;
    }

    <T> T completeJson(String systemPrompt, String userContent, Class<T> responseType);
}
