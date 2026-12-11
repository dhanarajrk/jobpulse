package com.jobpulse.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.dto.EventEnvelope;
import com.jobpulse.common.messaging.Messages;
import com.jobpulse.common.messaging.Messaging;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Publishes pending outbox rows every 30s until the broker confirms (spec 21.3). */
@Service
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository outbox;
    private final RabbitTemplate template;
    private final ObjectMapper mapper;

    public OutboxRelay(OutboxEventRepository outbox, RabbitTemplate template, ObjectMapper mapper) {
        this.outbox = outbox;
        this.template = template;
        this.mapper = mapper;
    }

    @Scheduled(fixedDelayString = "${jobpulse.messaging.outbox-delay-ms:30000}")
    public void publishPending() {
        for (OutboxEvent row : outbox.findByPublishedAtIsNullOrderByCreatedAtAsc()) {
            try {
                Instant occurredAt = row.getCreatedAt() == null ? Instant.now() : row.getCreatedAt();
                var envelope = new EventEnvelope(row.getId(), row.getType(), 1, occurredAt,
                        mapper.readTree(row.getPayload()));
                Messages.sendConfirmed(template, mapper, Messaging.EVENTS_EXCHANGE, row.getType(), envelope);
                row.markPublished(Instant.now());
                outbox.save(row);
            } catch (Exception e) {
                // Left unpublished: the next run retries. Never log the payload.
                log.warn("Outbox publish failed for {} {}: {}", row.getType(), row.getId(),
                        e.getClass().getSimpleName());
            }
        }
    }
}
