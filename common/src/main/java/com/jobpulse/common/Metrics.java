package com.jobpulse.common;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;

/** Null-safe metric helpers so tests and plain instantiations need no registry (spec 22.3). */
public final class Metrics {

    private Metrics() {
    }

    public static void increment(MeterRegistry registry, String name, String... tags) {
        incrementBy(registry, name, 1, tags);
    }

    public static void incrementBy(MeterRegistry registry, String name, long amount, String... tags) {
        if (registry != null && amount != 0) {
            Counter.builder(name).tags(tags).register(registry).increment(amount);
        }
    }

    public static void record(MeterRegistry registry, String name, Duration duration) {
        if (registry != null && duration != null) {
            Timer.builder(name).register(registry).record(duration);
        }
    }
}
