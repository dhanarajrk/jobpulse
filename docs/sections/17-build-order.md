## 17. Build Order

**Stage A: modular monolith**
- [ ] A1. Spring Boot skeleton, Postgres + Flyway, Compose for Postgres and Redis, `OwnerResolver`
- [ ] A2. Resume upload, text extraction, file deletion, PII stripping
- [ ] A3. Rule-based profile parser, skill normalizer, save profile
- [ ] A4. AI provider chain (Groq, Cloudflare, OpenRouter, Gemini) with AI-first parsing, falling back to the rule-based profile
- [ ] A5. Profile edit endpoints and React upload and review screens
- [ ] A6. `JobSource` interface, Greenhouse and Lever adapters, normalization, freshness, location and relevance filters, dedupe
- [ ] A7. Adzuna adapter, query generator, Redis cache
- [ ] A8. Scoring engine with golden tests
- [ ] A9. SSE endpoint, results UI with filters, deep links panel
- [ ] A10. Google login, users, JWT and refresh tokens, ownership checks, account deletion, privacy page
- [ ] A11. Saved searches and an in-process daily email digest

**Stage B: microservices and production**
- [ ] B1. Extract modules (including auth-service and notification-service), add the gateway, Compose for all services
- [ ] B2. Service-to-service REST with token relay and internal key, resilience audit, rate limiting, correlation ids
- [ ] B3. RabbitMQ: `user.deleted` with a transactional outbox, the digest pipeline, dead-letter queues, idempotency
- [ ] B4. Production hardening: Caddy and HTTPS, security headers, container hardening, per-service databases and users, secrets, backups
- [ ] B5. Observability: JSON logs, metrics, Prometheus, Grafana dashboards and alert rules
- [ ] B6. CI/CD, security scanning, integration and security tests, docs and runbook, deploy

**Phase 2: tailor agent**
- [ ] C1. Tailor agent backend (click-only trigger, cache, keyword matcher, tools, guardrails, fallback)
- [ ] C2. One-page resume renderer (Format 4, PDF and DOCX)
- [ ] C3. Tailor UI and final acceptance
