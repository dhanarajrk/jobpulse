package com.jobpulse.common.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/** Shared event envelope for RabbitMQ messages (spec 21.3): {messageId, type, version, occurredAt, payload}. */
public record EventEnvelope(UUID messageId, String type, int version, Instant occurredAt, JsonNode payload) {
}
