package com.jobpulse.matching;

/** One AI provider usable for tailoring (must support tool calling). Seam for scripted test fakes: no real API in tests. */
public interface TailorModel {
    String name();

    boolean isAvailable();

    /** Returns the model reply text (expected: draft JSON), using the read-only tools when the model chooses. */
    String complete(String system, String user, TailorTools tools);
}
