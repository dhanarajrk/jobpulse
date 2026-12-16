# AGENTS.md

Project: resume-based fresh job finder. Google login, upload a resume, parse it (optional free LLM, rule-based fallback), fetch fresh jobs from legal sources, score and stream them to a React UI, save searches with a daily email digest (RabbitMQ), production-ready deployment. Later: a click-triggered tailor agent that produces a one-page resume.

## How to work
- Do ONE task file at a time from `docs/tasks/` (for example "do docs/tasks/A3.md"). Read only the files that task lists.
- Do not read all of `docs/JOB_FINDER_SPEC.md` unless asked. It is split into `docs/sections/NN-*.md`.
- Do not start the next task, Stage B, or Phase 2 on your own.
- Keep files small: one class per file, short methods.
- Add tests with each feature. Run `mvn -q -B test` (backend) or `npm test` (web) before saying done.
- When a command fails, read only the failing part of the output.
- Ignore `target/`, `node_modules/`, `dist/` when searching.
- Docker disk space is tight: build serially (`COMPOSE_PARALLEL_LIMIT=1`), never run parallel full builds; after builds run `docker builder prune -a -f` and `docker image prune -f`, and check `docker system df` when space is low.

## Hard rules
1. No scraping of LinkedIn, Naukri, Indeed, Foundit or Glassdoor. Only official APIs, public ATS endpoints, and generated deep links.
2. AI parsing is tried first through the provider chain (Groq, Cloudflare Workers AI, OpenRouter, Gemini) and always falls back to the rule-based parser. The app must work with `AI_ENABLED=false` or no keys.
3. No PII (email, phone, address, personal links) sent to any LLM. Strip first.
4. Uploaded resume files are deleted right after text extraction. Never log resume text.
5. No secrets in code or git. Environment variables only.
6. Every external call needs a timeout, retry and circuit breaker (Resilience4j).
7. Ranking is deterministic code, never the LLM.
8. Do not add libraries, services, job sources or tools that are not in the spec. Ask first.
9. Where the spec says VERIFY, read the official docs and note differences in `docs/api.md`.
10. If a requirement conflicts with a provider's terms, stop and flag it.
11. Results are country-scoped (default India) with the user's state and cities ranked higher, and must mostly match the candidate's skills and experience level. Generic titles such as "Software Engineer 1" are allowed when skills match.
12. The tailor agent runs only when the user clicks "Tailor resume for this job" for one job. Never automatically, in the background or in bulk. Contact details are never sent to any AI provider.
13. Every protected endpoint needs a valid JWT and every resource an owner check (404 for others). Get the user only from `OwnerResolver`. Tokens only in httpOnly cookies. No passwords, no other login providers.
14. RabbitMQ is for events and background work only; anything a user waits for uses REST. Messages are durable, consumers idempotent, failures go to a dead-letter queue, and `user.deleted` uses the transactional outbox.
15. Production rules (spec section 22) are requirements: HTTPS, security headers, non-root containers, per-service database users, no published ports except Caddy, no secrets or personal data in logs, and a test for each rule.

## Stack (fixed)
Java 21, Spring Boot 3.x, Maven, Spring Security (OAuth2 client and resource server), PostgreSQL + Flyway, Redis, RabbitMQ (Spring AMQP), Spring Mail, Resilience4j, Micrometer + Prometheus + Grafana, PDFBox + POI, RestClient, React 18 + Vite in **JavaScript (JSX)** with Tailwind CSS and React Router, Docker Compose, Caddy, GitHub Actions, JUnit 5 + Mockito + Testcontainers + WireMock, Vitest. Phase 2 only: Spring AI.

Not used: TypeScript, Kafka, Zipkin/OpenTelemetry, Eureka, Config Server, Kubernetes, service mesh, Keycloak, Google JavaScript SDK, state libraries.

## Stages
- Stage A: single module `app/` with packages `resume`, `jobs`, `matching`, then `auth` (A10) and `notify` (A11). Packages talk only through interfaces.
- Stage B: split into api-gateway, auth-service, resume-service, job-aggregator-service, matching-service, notification-service (B1), then REST hardening (B2), RabbitMQ (B3), production hardening (B4), observability (B5), CI/CD and docs (B6).
- Phase 2: tailor agent in matching-service and one-page resume renderer in job-aggregator-service (tasks C1, C2, C3).

## Where things are
- Full spec: `docs/JOB_FINDER_SPEC.md` (the spec wins over every other doc)
- Reasons for decisions: `docs/SYSTEM_DESIGN.md` (read only if asked)
- Spec by section: `docs/sections/`
- Tasks in order: `docs/tasks/` A1 to A11, B1 to B6, C1 to C3, D1 (application tracking)

## Style
- Plain, readable code the author can explain in an interview.
- Constructor injection, records for DTOs, no reflection tricks.
- Commit after each finished task with a short message.
