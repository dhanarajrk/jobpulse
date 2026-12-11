package com.jobpulse.common.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/** Shared event envelope for the RabbitMQ events (B3); defined now so publishers agree on the shape. */
public record EventEnvelope(UUID id, String type, Instant occurredAt, UUID aggregateId, JsonNode payload) {
}
