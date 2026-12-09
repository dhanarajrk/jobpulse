## 5. Architecture

### 5.1 Two stages

- **Stage A (modular monolith):** one Spring Boot app `app/` with packages `resume`, `jobs`, `matching`, then `auth` (task A10) and `notify` (task A11). Packages talk only through interfaces.
- **Stage B (microservices and production):** extract each package into its own Maven module and service, add the gateway, RabbitMQ and the production hardening.

The final deliverable is Stage B. Stage A is a stepping stone; keep package boundaries clean so the split is mechanical.

### 5.2 Services (final state)

```
 Browser --HTTPS--> Caddy (static frontend + reverse proxy for /api)
                       |
                    api-gateway (8080: routing, JWT check, rate limit, CORS)
   |-- auth-service (8085): Google login, users, JWT + refresh tokens        -> PostgreSQL auth_db
   |-- resume-service (8081): upload, parse, profile CRUD                    -> PostgreSQL resume_db
   |-- job-aggregator-service (8082): sources, dedupe, SSE, tailor results   -> Redis
   |        '-- REST --> matching-service (8083): scoring, (Phase 2) tailor agent
   '-- notification-service (8084): saved searches, digest scheduler, email  -> PostgreSQL notify_db
 RabbitMQ: events and background work between services (section 21)
 AI providers (optional): called only by resume-service and matching-service
```

| Service | Port | Owns | Notes |
|---|---|---|---|
| api-gateway | 8080 | routing, rate limiting | only entry point behind Caddy; validates the JWT |
| auth-service | 8085 | `auth_db` (users, refresh tokens, outbox) | Google login, token issuing, account deletion |
| resume-service | 8081 | `resume_db` (`candidate_profile`) | LLM-first parser with rule-based fallback |
| job-aggregator-service | 8082 | Redis cache, search state, tailor results | fan-out, normalize, dedupe, SSE; Phase 2: resume rendering |
| matching-service | 8083 | none (stateless) | scoring; Phase 2 hosts the tailor agent |
| notification-service | 8084 | `notify_db` (saved searches, digest log) | scheduler, digest pipeline, email |

Rules:
- Services never read another service's database.
- REST is for anything a user waits for. RabbitMQ is for events and background work.
- `/internal/**` endpoints are never routed by the gateway and require the `X-Internal-Key` header.
- Every service validates the JWT itself (defence in depth) and checks ownership where it owns the data.
