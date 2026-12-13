package com.jobpulse.common;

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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Resilience4j timeout + retry + circuit breaker for outbound calls (spec 15): 8 s timeout,
 * at most 2 retries with exponential backoff, breaker opens at 50% failures over a 10-call window.
 * Only transient failures (5xx, 429, connection/read errors, timeouts) are retried and counted
 * by the breaker; a 404 or other 4xx is a definitive answer, not a sick dependency.
 */
public class ResilientCall {

    static final Predicate<Throwable> TRANSIENT = ResilientCall::isTransient;

    private final CircuitBreakerRegistry circuitBreakers;
    private final RetryRegistry retries;
    private final TimeLimiterRegistry timers;
    private final Retry tailorRetry;
    private final TimeLimiter tailorTimer;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public ResilientCall() {
        CircuitBreakerConfig breakerConfig = CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .recordException(TRANSIENT)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build();
        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(3)
                .intervalFunction(IntervalFunction.ofExponentialBackoff(Duration.ofMillis(200), 2.0))
                .retryOnException(TRANSIENT)
                .build();
        TimeLimiterConfig timerConfig = TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(8))
                .build();
        // Tailor POST runs the matching agent's 30s budget: the default 8s timeout would 500 every
        // slow run, and retries would bill the AI up to 3x. Dedicated instances: one attempt, 45s ceiling.
        // (Built directly: registry named configs proved unreliable in this resilience4j version.)
        this.tailorRetry = Retry.of("matching-tailor", RetryConfig.custom()
                .maxAttempts(1)
                .intervalFunction(IntervalFunction.ofExponentialBackoff(Duration.ofMillis(200), 2.0))
                .retryOnException(TRANSIENT)
                .build());
        this.tailorTimer = TimeLimiter.of("matching-tailor", TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(45))
                .build());
        this.circuitBreakers = CircuitBreakerRegistry.of(breakerConfig);
        this.retries = RetryRegistry.of(retryConfig);
        this.timers = TimeLimiterRegistry.of(timerConfig);
    }

    /** Runs {@code supplier} under the timeout, retry and breaker registered as {@code name}. */
    public <T> T call(String name, Supplier<T> supplier) {
        CircuitBreaker breaker = circuitBreakers.circuitBreaker(name);
        boolean tailor = "matching-tailor".equals(name);
        Retry retry = tailor ? tailorRetry : retries.retry(name);
        TimeLimiter timer = tailor ? tailorTimer : timers.timeLimiter(name);
        Supplier<T> timed = () -> {
            try {
                return timer.executeFutureSupplier(() -> CompletableFuture.supplyAsync(supplier, executor));
            } catch (TimeoutException e) {
                throw new RuntimeException(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            } catch (Exception e) {
                // executeFutureSupplier may surface the supplier's exception directly or wrapped
                // in Execution/CompletionException; clients catch RestClientResponseException for
                // 404s, so the original runtime exception must be rethrown unwrapped.
                Throwable cause = e;
                while ((cause instanceof ExecutionException
                        || cause instanceof java.util.concurrent.CompletionException) && cause.getCause() != null) {
                    cause = cause.getCause();
                }
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new RuntimeException(cause);
            }
        };
        Supplier<T> retried = Retry.decorateSupplier(retry, timed);
        return CircuitBreaker.decorateSupplier(breaker, retried).get();
    }

    static boolean isTransient(Throwable throwable) {
        for (Throwable current = throwable; current != null; current = current.getCause()) {
            if (current instanceof TimeoutException || current instanceof ResourceAccessException) {
                return true;
            }
            if (current instanceof RestClientResponseException response) {
                return response.getStatusCode().is5xxServerError()
                        || response.getStatusCode().value() == 429;
            }
        }
        return false;
    }
}
