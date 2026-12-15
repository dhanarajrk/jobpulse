package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** FreshnessFilter: maxAgeDays 0 means any age (the "Any age" UI option). */
class FreshnessFilterTest {

    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");
    private final FreshnessFilter filter = new FreshnessFilter();

    @Test
    void zeroDaysKeepsJobsOfAnyAge() {
        assertThat(filter.keep(job(NOW.minusSeconds(400L * 86400)), NOW, 0)).isTrue();
    }

    @Test
    void positiveDaysDropOlderJobs() {
        assertThat(filter.keep(job(NOW.minusSeconds(30L * 86400)), NOW, 7)).isFalse();
        assertThat(filter.keep(job(NOW.minusSeconds(3L * 86400)), NOW, 7)).isTrue();
    }

    @Test
    void undatedJobsAreKept() {
        assertThat(filter.keep(job(null), NOW, 7)).isTrue();
    }

    private static Job job(Instant postedAt) {
        return new Job("id", "greenhouse", "Dev", "Acme", "Pune", "IN", "Maharashtra", "Pune",
                false, "full-time", null, "desc", "https://x.example/1", postedAt, postedAt, List.of());
    }
}
