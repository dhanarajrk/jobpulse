package com.jobpulse.jobs;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Programmatic breaker + retry + timeout per source instance. */
public class Resilience {

    private final CircuitBreakerRegistry circuitBreakers;
    private final RetryRegistry retries;
    private final TimeLimiterRegistry timers;

    public Resilience() {
        CircuitBreakerConfig breakerConfig = CircuitBreakerConfig.custom()
                .failureRateThreshold(50)
                .slidingWindowSize(10)
                .minimumNumberOfCalls(10)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .build();
        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(3)
                .intervalFunction(IntervalFunction.ofExponentialBackoff(Duration.ofMillis(500), 2.0))
                .build();
        TimeLimiterConfig timerConfig = TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(8))
                .build();
        this.circuitBreakers = CircuitBreakerRegistry.of(breakerConfig);
        this.retries = RetryRegistry.of(retryConfig);
        this.timers = TimeLimiterRegistry.of(timerConfig);
    }

    public <T> T call(String instance, Supplier<T> supplier) {
        CircuitBreaker breaker = circuitBreakers.circuitBreaker(instance);
        Retry retry = retries.retry(instance);
        TimeLimiter timer = timers.timeLimiter(instance);
        Callable<T> timed = TimeLimiter.decorateFutureSupplier(timer,
                () -> CompletableFuture.supplyAsync(supplier));
        Supplier<T> withRetry = Retry.decorateSupplier(retry, () -> {
            try {
                return timed.call();
            } catch (Exception e) {
                throw new RuntimeException("Call to " + instance + " failed", e);
            }
        });
        return CircuitBreaker.decorateSupplier(breaker, withRetry).get();
    }
}
