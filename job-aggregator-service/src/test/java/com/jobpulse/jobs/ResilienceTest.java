package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientResponseException;

/** Retry policy: definitive 4xx answers fail fast; only transient failures are retried. */
class ResilienceTest {

    @Test
    void definitive404IsNotRetried() {
        Resilience resilience = new Resilience();
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> resilience.call("lever", () -> {
            calls.incrementAndGet();
            throw new RestClientResponseException("not found", HttpStatus.NOT_FOUND, "Not Found",
                    null, null, null);
        })).isInstanceOf(RuntimeException.class);

        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void serverErrorIsRetriedUpToMaxAttempts() {
        Resilience resilience = new Resilience();
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> resilience.call("greenhouse", () -> {
            calls.incrementAndGet();
            throw new RestClientResponseException("down", HttpStatus.SERVICE_UNAVAILABLE, "Unavailable",
                    null, null, null);
        })).isInstanceOf(RuntimeException.class);

        assertThat(calls.get()).isEqualTo(3);
    }

    @Test
    void slowCallIsCutOffByTheDeadline() throws Exception {
        Resilience resilience = new Resilience(Duration.ofMillis(200));
        CountDownLatch started = new CountDownLatch(1);

        long start = System.nanoTime();
        assertThatThrownBy(() -> resilience.call("slow-board", () -> {
            started.countDown();
            try {
                Thread.sleep(30_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "late";
        })).isInstanceOf(RuntimeException.class);

        assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertThat(elapsedMs).isLessThan(6_000);
    }
}
