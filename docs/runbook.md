# Runbook

## Replay a dead-lettered message (DLQ)

Queues: `digest.requested`, `email.send`, `resume.user-deleted`,
`notify.user-deleted`, `aggregator.user-deleted` — every queue has a `<queue>.dlq`
dead-letter queue fed by the
`jobfinder.dlx` exchange. A message lands there after 3 failed attempts (manual ack +
`basicNack(tag, false, false)`).

1. **Inspect.** Management UI is internal-network only — from a container or host on the
   Compose network, e.g. `docker compose exec rabbitmq rabbitmqctl list_queues name messages`
   and check the relevant `.dlq`. Use the management UI (port 15672, internal) or
   `rabbitmqctl get` to read one message body without consuming the rest.
2. **Fix the cause first** (bad data in Postgres, downstream down, mail server fixed).
   Replaying before the fix just dead-letters it again.
3. **Republish the unchanged body** to the original destination:
   - `digest.requested` / `email.send`: default exchange `""`, routing key = queue name.
   - `user.deleted`: exchange `jobfinder.events`, routing key `user.deleted`.
4. **Check idempotency.** Notification workers record the envelope `messageId` in
   `processed_message` only after successful handling (or when the saved search is gone),
   so a dead-lettered message normally has no row and replays cleanly. If a row exists for
   that `messageId`, delete it before replaying — otherwise the worker will skip the message.
   `email.send` republication is also deduped by a deterministic message id derived from the
   `digest.requested` message id, so a redelivered digest cannot send a second email.
5. **Verify.** Watch the queue drain and confirm the effect: `digest_log` row for
   `email.send`, saved searches gone for `user.deleted`.
6. **Pure garbage does not get replayed.** A poison message that is not valid JSON/envelope
   (e.g. sent by hand to test the DLQ) should be dropped from the `.dlq`, not republished.

Notes: messages are at-least-once; consumers are idempotent via `processed_message`.
`processed_message` rows older than 14 days are eligible for cleanup (not yet automated).

## RabbitMQ unavailable

Uploads, searches and tailoring do not use RabbitMQ and keep working. Account deletion
still completes: auth-service writes the `outbox_event` row in the same transaction and
`OutboxRelay` publishes it every 30 s once the broker confirms, so digests and purges
resume when RabbitMQ returns. Look for unpublished `outbox_event` rows to see the backlog.

## Changing RabbitMQ definitions

`deploy/rabbitmq/definitions.json` is imported only into an empty data directory. After
changing users, permissions, exchanges or queues, remove the volume
(`docker compose down` + delete `rabbitmq-data`, or start a fresh volume) and boot again;
then verify with `rabbitmqctl list_users` (expect no `guest`) and `list_queues`.
