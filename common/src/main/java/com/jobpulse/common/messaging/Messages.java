package com.jobpulse.common.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.dto.EventEnvelope;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

/** Envelope (de)serialization and confirmed publishing. Manual JSON so no converter bean is needed anywhere. */
public final class Messages {

    private static final Duration CONFIRM_TIMEOUT = Duration.ofSeconds(10);

    private Messages() {
    }

    /** Publishes persistently and waits for the broker confirm; an unroutable message (returned) also fails. */
    public static void sendConfirmed(RabbitTemplate template, ObjectMapper mapper, String exchange,
            String routingKey, EventEnvelope envelope) {
        String body;
        try {
            body = mapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize event", e);
        }
        CorrelationData correlation = new CorrelationData(envelope.messageId().toString());
        MessagePostProcessor persistent = message -> {
            message.getMessageProperties().setContentType(MessageProperties.CONTENT_TYPE_JSON);
            message.getMessageProperties().setDeliveryMode(
                    org.springframework.amqp.core.MessageDeliveryMode.PERSISTENT);
            message.getMessageProperties().setMessageId(envelope.messageId().toString());
            return message;
        };
        template.convertAndSend(exchange, routingKey, body, persistent, correlation);
        CorrelationData.Confirm confirm;
        try {
            confirm = correlation.getFuture().get(CONFIRM_TIMEOUT.toSeconds(), java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted waiting for broker confirm", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Broker confirm failed", e);
        }
        if (correlation.getReturned() != null) {
            throw new IllegalStateException("Message returned as unroutable");
        }
        if (confirm == null || !confirm.isAck()) {
            throw new IllegalStateException("Broker nacked message: " + (confirm == null ? "no confirm" : confirm.getReason()));
        }
    }

    public static EventEnvelope parse(ObjectMapper mapper, String body) {
        try {
            return mapper.readValue(body, EventEnvelope.class);
        } catch (IOException e) {
            throw new IllegalArgumentException("Unparseable event envelope", e);
        }
    }

    public static UUID payloadId(EventEnvelope envelope, String field) {
        var node = envelope.payload() == null ? null : envelope.payload().get(field);
        if (node == null || !node.isTextual()) {
            throw new IllegalArgumentException("Missing payload field: " + field);
        }
        return UUID.fromString(node.asText());
    }
}
