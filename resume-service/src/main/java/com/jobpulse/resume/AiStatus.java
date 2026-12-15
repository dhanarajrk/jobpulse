package com.jobpulse.resume;

import java.util.List;

/** Which AI providers the upload page can name while parsing. Provider names and model ids only, never keys. */
public record AiStatus(boolean enabled, List<ProviderInfo> providers, String currentProvider) {

    public record ProviderInfo(String name, List<String> models) {
    }
}
