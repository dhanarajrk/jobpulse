# ADR-0003: RabbitMQ for events/background work; transactional outbox for `user.deleted`

Status: accepted (B3).

## Context

Account deletion must remove a user's data in every service, and the daily
digest is background work. Messaging must survive consumer crashes without
duplicating emails, and user-facing requests must not wait on the broker
(searches/uploads keep working with RabbitMQ stopped).

## Decision

- RabbitMQ carries **events and background jobs only** (`user.deleted`,
  `digest.requested`, `email.send`); anything a user waits for is REST/SSE.
- auth-service deletes the user and writes an `outbox_event` row in the same
  transaction; `OutboxRelay` publishes it after commit, so deletion is not
  lost if the broker is down.
- Messages are durable, consumed with manual ack, idempotent via
  `processed_message` (envelope `messageId` recorded after handling), and
  dead-letter to a `<queue>.dlq` after 3 failed attempts.
- One RabbitMQ user per service; least-privilege permissions in
  `deploy/rabbitmq/definitions.json`.

## Consequences

- At-least-once delivery is safe: redelivery cannot send a second digest
  email (deterministic dedupe id).
- A poison message lands in the DLQ instead of blocking a queue; replay
  procedure is in `docs/runbook.md`.
- Deletion is eventually consistent across services (well under a minute in
  tests), and completes after a consumer failure + retry.
