package com.jobpulse.common.messaging;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.rabbitmq.client.Channel;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class ManualAckTest {

    private final ManualAck manual = new ManualAck(1);

    @Test
    void acksAfterTransientFailures() throws Exception {
        Channel channel = mock(Channel.class);
        AtomicInteger attempts = new AtomicInteger();
        manual.handle(channel, 7L, () -> {
            if (attempts.incrementAndGet() < 3) {
                throw new IllegalStateException("boom");
            }
        });
        verify(channel, times(1)).basicAck(7L, false);
    }

    @Test
    void nacksToDeadLetterAfterThreeAttempts() throws Exception {
        Channel channel = mock(Channel.class);
        AtomicInteger attempts = new AtomicInteger();
        manual.handle(channel, 9L, () -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("always");
        });
        InOrder order = inOrder(channel);
        order.verify(channel).basicNack(9L, false, false);
        org.assertj.core.api.Assertions.assertThat(attempts.get()).isEqualTo(3);
    }
}
