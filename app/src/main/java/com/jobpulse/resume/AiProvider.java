package com.jobpulse.resume;

/** One optional LLM provider. Implementations are tried in {@link AiProviderChain} order. */
public interface AiProvider {

    String name();

    /** False when no key is configured or the provider itself knows it is unavailable. */
    boolean isAvailable();

    <T> T completeJson(String systemPrompt, String userContent, Class<T> responseType);
}
