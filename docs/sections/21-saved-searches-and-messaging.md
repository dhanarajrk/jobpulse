## 21. Saved Searches, Digests and Messaging (RabbitMQ)

### 21.1 What it does
A user saves a search. Once a day the app re-runs it and emails the new matching jobs, if any. The same RabbitMQ setup also carries account-deletion events between services.

### 21.2 Saved search
Fields: name, profile snapshot, search form values, `digestEnabled`, the owner's email copied from the token when it is created. Maximum 5 per user.

### 21.3 Daily digest pipeline (notification-service)
1. **Scheduler** (`DIGEST_CRON`, default 07:30 in Asia/Kolkata). It runs on one instance only (database lock). For every saved search with the digest enabled and not run in the last 20 hours it publishes `digest.requested {savedSearchId}`.
2. **Worker** consumes `digest.requested`, calls job-aggregator `POST /internal/searches/run` (maxAge 1 day, scored jobs), keeps jobs with `score >= DIGEST_MIN_SCORE`, removes jobs already in `digest_log`, takes the top 10, and publishes `email.send` if any remain.
3. **Mailer** consumes `email.send`, sends the email over SMTP and records the jobs in `digest_log`.
4. Delivery is at-least-once. `processed_message` makes consumers idempotent. A permanent failure ends in the dead-letter queue.
- In Stage A (task A11) the same logic runs in one process with no RabbitMQ.

### 21.4 Email
Plain text plus simple HTML. Subject "N new jobs for {search name}". Each job shows title, company, location, score, posted time and the Apply link. The footer has a one-click unsubscribe link, a link to manage saved searches, and the `List-Unsubscribe` and `List-Unsubscribe-Post: List-Unsubscribe=One-Click` headers. Emails never contain resume content or contact details.

### 21.5 RabbitMQ topology (declared in code)
- Topic exchange `jobfinder.events` with routing key `user.deleted`. Each consumer has its own queue bound to it (`resume.user-deleted`, `notify.user-deleted`, `aggregator.user-deleted`) so every service receives every deletion.
- Work queues `digest.requested` and `email.send`, each with its own dead-letter queue (`*.dlq`).
- All exchanges and queues are durable, messages are persistent, publishers use confirms, consumers use manual acknowledgements with prefetch 5, and retries use exponential backoff (3 attempts) before the message goes to the dead-letter queue. A documented procedure replays the dead-letter queues.
- Message envelope: `{messageId, type, version, occurredAt, payload}`. Event classes live in `common`.
- **Transactional outbox for `user.deleted`:** auth-service writes the event to `outbox_event` in the same transaction as the user deletion, and a relay publishes pending rows every 30 s until the broker confirms, so a deletion is never lost.
- Security: no default `guest` user, one RabbitMQ user per service with permissions limited to its own queues, management UI and metrics on the internal network only, no public ports.
- RabbitMQ is never on a path a user waits for. If it is down, uploads, searches and tailoring work, and digests resume when it returns.

### 21.6 Unsubscribe
Signed token (HMAC-SHA256 with `UNSUBSCRIBE_SIGNING_KEY`) containing the saved search id and an expiry of 1 year. The link in the email opens a confirmation page whose button POSTs to disable the digest (this stops email scanners from unsubscribing people by prefetching links). The RFC 8058 one-click header posts directly.

### 21.7 Email provider
Free SMTP (for example a Gmail app password or a free transactional tier). **VERIFY** the current free limits and keep volume small. SPF and DKIM apply only if sending from your own domain. Use MailHog in development.
