package com.jobpulse.jobs;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.core.IntervalFunction;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/** Programmatic breaker + retry + timeout per source instance. */
public class Resilience {

    private final CircuitBreakerRegistry circuitBreakers;
    private final RetryRegistry retries;
    private final Duration timeout;
    // Platform threads, deliberately not virtual: HttpURLConnection reads pin virtual carriers, and
    // this container has 1 CPU — one pinned carrier starved every queued board (the ~67s pile-up).
    private final ExecutorService executor = Executors.newCachedThreadPool();

    public Resilience() {
        this(Duration.ofSeconds(15));
    }

    Resilience(Duration timeout) {
        this(timeout, false);
    }

    /**
     * @param ignoreQuota quota failures (429/quota body) are neither retried nor recorded: the caller
     *                    rotates API keys instead, so retrying the dead key only burns the fetch budget.
     *                    Keep the quota detection in sync with JSearchSource.quotaExhausted.
     */
    Resilience(Duration timeout, boolean ignoreQuota) {
        this.timeout = timeout;
        java.util.function.Predicate<Throwable> counted = t -> isTransient(t) && !(ignoreQuota && mentionsQuota(t));
        CircuitBreakerConfig breakerConfig = CircuitBreakerConfig.custom()
                .failureRateThreshold(50)
                .slidingWindowSize(10)
                .minimumNumberOfCalls(10)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .recordException(counted)
                .build();
        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(3)
                .intervalFunction(IntervalFunction.ofExponentialBackoff(Duration.ofMillis(500), 2.0))
                .retryOnException(counted)
                .build();
        this.circuitBreakers = CircuitBreakerRegistry.of(breakerConfig);
        this.retries = RetryRegistry.of(retryConfig);
    }

    public <T> T call(String instance, Supplier<T> supplier) {
        CircuitBreaker breaker = circuitBreakers.circuitBreaker(instance);
        Retry retry = retries.retry(instance);
        // JDK Future.get is the deadline we actually observe: a TimeLimiter cancel cannot unblock a
        // socket read stuck in slow-drip, and its abandoned attempts piled up behind the caller.
        Supplier<T> timedCall = () -> {
            Future<T> future = executor.submit(supplier::get);
            try {
                return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                future.cancel(true);
                throw new RuntimeException(e);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new RuntimeException(cause);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        };
        Supplier<T> withRetry = Retry.decorateSupplier(retry, timedCall);
        return CircuitBreaker.decorateSupplier(breaker, withRetry).get();
    }

    private static boolean mentionsQuota(Throwable throwable) {
        for (Throwable current = throwable; current != null; current = current.getCause()) {
            if (current instanceof RestClientResponseException response
                    && response.getStatusCode().value() == 429) {
                return true;
            }
            String message = current.getMessage() == null ? "" : current.getMessage().toLowerCase(java.util.Locale.ROOT);
            if (message.contains("quota") || (message.contains("exceed") && message.contains("limit"))) {
                return true;
            }
        }
        return false;
    }

    // Only transient failures are retried (mirrors common ResilientCall): a 404 board is a definitive
    // answer — retrying it per slug burned the per-source 8s budget and surfaced as a fake timeout.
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
