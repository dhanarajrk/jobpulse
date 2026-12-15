package com.jobpulse.matching;

import java.util.List;

/** One AI provider usable for tailoring (must support tool calling). Seam for scripted test fakes: no real API in tests. */
public interface TailorModel {
    String name();

    boolean isAvailable();

    /** Configured model ids in try order (empty when the provider does not expose them). */
    default List<String> models() {
        return List.of();
    }

    /** Model that actually answered the last call, when the provider reported it; else null. */
    default String lastModel() {
        return null;
    }

    /** Returns the model reply text (expected: draft JSON), using the read-only tools when the model chooses. */
    String complete(String system, String user, TailorTools tools);
}
