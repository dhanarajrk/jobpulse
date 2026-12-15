package com.jobpulse.resume;

import com.jobpulse.common.Metrics;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.micrometer.core.instrument.MeterRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.ResourceAccessException;

/**
 * Tries providers in configured order. A 429, a timeout or an open circuit puts a provider in
 * a short cooldown. Invalid JSON gets one retry on the same provider. The whole chain shares
 * one deadline, so a slow provider cannot use the next provider's time.
 */
public class AiProviderChain {

    private static final Logger log = LoggerFactory.getLogger(AiProviderChain.class);
    private static final int INVALID_JSON_ATTEMPTS = 2;
    private static final int TIMEOUT_STATUS = 408;

    private final List<Guard> guards;
    private final Duration budget;
    private final Duration cooldown;
    private final Map<String, Instant> cooldownUntil = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final MeterRegistry meters;
    // Set on the caller thread at success; providers run on virtual threads but the caller blocks here.
    private final ThreadLocal<String> lastSuccessful = new ThreadLocal<>();
    // Provider/model currently being tried; read by the status endpoint while a parse runs.
    private volatile String currentAttempt;

    public AiProviderChain(List<AiProvider> providers, Duration budget, Duration cooldown, Duration providerTimeout) {
        this(providers, budget, cooldown, providerTimeout, null);
    }

    public AiProviderChain(List<AiProvider> providers, Duration budget, Duration cooldown, Duration providerTimeout,
            MeterRegistry meters) {
        this.budget = budget;
        this.cooldown = cooldown;
        this.meters = meters;
        this.guards = providers.stream().map(provider -> new Guard(provider, providerTimeout)).toList();
    }

    public boolean isEmpty() {
        return guards.isEmpty();
    }

    /** Providers in the order they are tried; used by the status endpoint only. */
    public List<AiProvider> providers() {
        return guards.stream().map(Guard::provider).toList();
    }

    /** Returns and clears the label of the provider that answered this thread's last call, if any. */
    public String consumeLastSuccessful() {
        String label = lastSuccessful.get();
        lastSuccessful.remove();
        return label;
    }

    /** Label of the provider/model currently being tried, or null when no parse is running. */
    public String currentAttempt() {
        return currentAttempt;
    }

    private static String attemptLabel(AiProvider provider) {
        return provider.models() == null || provider.models().isEmpty()
                ? provider.name()
                : provider.name() + " (" + provider.models().get(0) + ")";
    }

    private static String label(AiProvider provider) {
        String served = provider.lastModel();
        return served != null && !served.isBlank() && !served.equals(provider.name())
                ? provider.name() + " (" + served + ")"
                : provider.name();
    }

    public <T> T completeJson(String systemPrompt, String userContent, Class<T> responseType) {
        long deadline = System.nanoTime() + budget.toNanos();
        RuntimeException last = null;
        for (Guard guard : guards) {
            if (!isAvailable(guard)) {
                continue;
            }
            currentAttempt = attemptLabel(guard.provider());
            for (int attempt = 0; attempt < INVALID_JSON_ATTEMPTS; attempt++) {
                long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (remaining <= 0) {
                    currentAttempt = null;
                    throw new AiUnavailableException("The AI chain ran out of time.", last);
                }
                try {
                    T result = call(guard, systemPrompt, userContent, responseType, remaining);
                    Metrics.increment(meters, "ai_calls_total", "provider", guard.provider().name(), "outcome", "success");
                    lastSuccessful.set(label(guard.provider()));
                    currentAttempt = null;
                    return result;
                } catch (InvalidAiResponseException e) {
                    Metrics.increment(meters, "ai_calls_total", "provider", guard.provider().name(), "outcome", "error");
                    warnFailure(guard, e);
                    last = e;
                } catch (CallNotPermittedException e) {
                    Metrics.increment(meters, "ai_calls_total", "provider", guard.provider().name(), "outcome", "error");
                    warnFailure(guard, e);
                    coolDown(guard);
                    last = e;
                    break;
                } catch (AiHttpException e) {
                    Metrics.increment(meters, "ai_calls_total", "provider", guard.provider().name(), "outcome", "error");
                    warnFailure(guard, e);
                    if (e.status() == 429 || e.status() == 503 || e.status() == TIMEOUT_STATUS) {
                        coolDown(guard);
                    }
                    last = e;
                    break;
                } catch (ResourceAccessException e) {
                    Metrics.increment(meters, "ai_calls_total", "provider", guard.provider().name(), "outcome", "error");
                    warnFailure(guard, e);
                    if (isTimeout(e)) {
                        coolDown(guard);
                    }
                    last = e;
                    break;
                } catch (RuntimeException e) {
                    Metrics.increment(meters, "ai_calls_total", "provider", guard.provider().name(), "outcome", "error");
                    warnFailure(guard, e);
                    last = e;
                    break;
                }
            }
        }
        currentAttempt = null;
        throw new AiUnavailableException("No AI provider returned a valid profile.", last);
    }

    private <T> T call(Guard guard, String systemPrompt, String userContent, Class<T> responseType,
            long remainingMillis) {
        Supplier<T> supplier = () -> guard.provider().completeJson(systemPrompt, userContent, responseType);
        Supplier<T> timed = () -> {
            try {
                return guard.timeLimiter().executeFutureSupplier(
                        () -> CompletableFuture.supplyAsync(supplier, executor));
            } catch (TimeoutException e) {
                throw new AiHttpException(guard.provider().name(), TIMEOUT_STATUS);
            } catch (Exception e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new AiUnavailableException("The provider call failed.", cause);
            }
        };
        Supplier<T> retried = Retry.decorateSupplier(guard.retry(), timed);
        Supplier<T> guarded = CircuitBreaker.decorateSupplier(guard.circuitBreaker(), retried);
        Future<T> future = executor.submit(guarded::get);
        try {
            return future.get(remainingMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new AiHttpException(guard.provider().name(), TIMEOUT_STATUS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiHttpException(guard.provider().name(), TIMEOUT_STATUS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                if (isTimeout(runtime)) {
                    throw new AiHttpException(guard.provider().name(), TIMEOUT_STATUS);
                }
                throw runtime;
            }
            throw new AiUnavailableException("A provider failed.", e.getCause());
        }
    }

    private boolean isAvailable(Guard guard) {
        Instant until = cooldownUntil.get(guard.provider().name());
        if (until != null && Instant.now().isBefore(until)) {
            return false;
        }
        return guard.provider().isAvailable()
                && guard.circuitBreaker().getState() != CircuitBreaker.State.OPEN;
    }

    // Failure detail is provider name + exception class/status only: provider messages can embed request data.
    private void warnFailure(Guard guard, Exception e) {
        String detail = e instanceof AiHttpException http ? "status=" + http.status()
                : e instanceof InvalidAiResponseException invalid ? invalid.getMessage()
                : e.getClass().getSimpleName();
        log.warn("AI provider {} failed: {}", guard.provider().name(), detail);
    }

    private void coolDown(Guard guard) {
        cooldownUntil.put(guard.provider().name(), Instant.now().plus(cooldown));
        log.info("AI provider {} is cooling down for {} s.", guard.provider().name(), cooldown.toSeconds());
    }

    private static boolean isTimeout(Throwable throwable) {
        for (Throwable current = throwable; current != null; current = current.getCause()) {
            if (current instanceof TimeoutException) {
                return true;
            }
        }
        return false;
    }

    @PreDestroy
    void shutdown() {
        executor.close();
    }

    private record Guard(AiProvider provider, CircuitBreaker circuitBreaker, Retry retry, TimeLimiter timeLimiter) {

        private Guard(AiProvider provider, Duration providerTimeout) {
            this(
                    provider,
                    CircuitBreaker.of("ai-" + provider.name(), CircuitBreakerConfig.custom()
                            .slidingWindowSize(10)
                            .minimumNumberOfCalls(10)
                            .failureRateThreshold(50)
                            .waitDurationInOpenState(Duration.ofSeconds(30))
                            .build()),
                    Retry.of("ai-" + provider.name(), RetryConfig.custom()
                            .maxAttempts(3)
                            .intervalFunction(IntervalFunction.ofExponentialBackoff(Duration.ofMillis(200), 2.0))
                            .retryExceptions(ResourceAccessException.class)
                            .build()),
                    TimeLimiter.of("ai-" + provider.name(), TimeLimiterConfig.custom()
                            .timeoutDuration(providerTimeout)
                            .build()));
        }
    }
}
