## 15. Non-Functional Requirements

**Performance targets**
- First SSE result within 5 s on a warm cache; full search under 15 s.
- Resume parsing under 15 s with AI and under 5 s without.
- p95 under 500 ms for ordinary API calls (not search or AI).

**Resilience**
- Per-source and per-provider timeout 8 s; retry max 2 with exponential backoff; circuit breaker opens at 50% failures over 10 calls. Total AI chain budget 15 s.
- Graceful degradation: a failing source, AI provider, matching-service, Redis or RabbitMQ must reduce functionality, not break the app (see the failure table in `docs/SYSTEM_DESIGN.md`).
- Realistic availability: a single VM, so best-effort. This is production-standard for a small deployment, not highly available.

**Rate limits (Redis token bucket at the gateway)**

| Scope | Limit |
|---|---|
| Per user, general | 60 requests per minute |
| `POST /resumes` | 5 per hour per user |
| `POST /searches` | 30 per hour per user |
| Tailor | 10 per hour per user |
| Auth endpoints | 20 per minute per IP |
| Per IP, anonymous | 30 requests per minute |

If Redis is down, general limits fail open, but `POST /resumes` and tailor fall back to an in-memory per-instance limit because they cost money or quota.

**Logging**
- JSON logs with `requestId` (created at the gateway and propagated in `X-Request-Id`), `userId` (the UUID, never the email) and service name.
- Never log resume text, contact details, tokens, cookies, API keys or email bodies.
- Docker log rotation (10 MB, 5 files).

**Metrics:** section 22.3. **Accessibility:** forms have labels, the UI works by keyboard and is responsive down to phone width.
