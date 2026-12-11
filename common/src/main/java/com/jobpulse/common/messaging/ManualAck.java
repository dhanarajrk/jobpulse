package com.jobpulse.common.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Bounded in-listener retry for MANUAL ack (spec 21.3: 3 attempts, backoff, then DLQ).
 * Container retry is not used: Spring AMQP warns it combines badly with manual acknowledgement.
 * The handler runs in its own transaction, so ack happens only after commit.
 */
@Component
public class ManualAck {

    private static final Logger log = LoggerFactory.getLogger(ManualAck.class);
    private static final int MAX_ATTEMPTS = 3;

    private final long retryDelayMs;

    public ManualAck(@Value("${jobpulse.messaging.retry-delay-ms:1000}") long retryDelayMs) {
        this.retryDelayMs = retryDelayMs;
    }

    public void handle(Channel channel, long deliveryTag, Runnable handler) throws IOException {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                handler.run();
                channel.basicAck(deliveryTag, false);
                return;
            } catch (RuntimeException e) {
                log.warn("Message handling attempt {} failed: {}", attempt, e.getClass().getSimpleName());
                if (attempt < MAX_ATTEMPTS) {
                    sleep(backoff(attempt));
                }
            }
        }
        channel.basicNack(deliveryTag, false, false);
    }

    /** Visible for tests. */
    long backoff(int attempt) {
        return retryDelayMs << (attempt - 1);
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during retry backoff", e);
        }
    }
}
