## 22. Production Readiness

This is production-standard for a small deployment, not production-scale. The honest limits: one VM, no high availability, no multi-region.

### 22.1 Security checklist
- HTTPS only through Caddy with automatic certificates, HTTP redirected to HTTPS, HSTS.
- Response headers: `Content-Security-Policy` (no inline scripts), `Strict-Transport-Security`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy`, `frame-ancestors 'none'`.
- Cookies, CORS and CSRF as in section 20. Bean Validation on every request body. Parameterized queries only (JPA).
- Upload hardening: 5 MB limit, magic-byte check, DOCX unzip limits (at most 50 MB uncompressed and 1,000 entries), PDF page cap of 10, parse inside a bounded thread pool with a timeout, no executable content handled.
- No user-supplied URL is ever fetched by the server (no SSRF surface). Job HTML is stripped to plain text.
- Least privilege: one database user per service with rights only on its own database; Redis password; one RabbitMQ user per service.
- Containers: non-root user, read-only root filesystem with tmpfs where needed, `cap_drop: [ALL]`, `no-new-privileges`, memory and CPU limits, pinned base image versions, JRE-only images.
- Network: only Caddy publishes ports 80 and 443; every other container is on an internal Docker network. Actuator beyond the health endpoints, the Prometheus endpoint, springdoc, RabbitMQ management and Grafana are not publicly reachable.
- Supply chain: Dependabot, CodeQL, dependency review, secret scanning (gitleaks in CI), Trivy scan of images (fail on fixed high or critical findings).

### 22.2 Reliability
- Liveness and readiness probes (Actuator health groups) wired to Compose healthchecks and `depends_on` with `condition: service_healthy`; restart policy `unless-stopped`; graceful shutdown (`server.shutdown=graceful`).
- JVM sized for the container (`-XX:MaxRAMPercentage`, 384 to 512 MB per service); bounded database pools and thread pools.
- Flyway migrations are forward-only and backward compatible, so a rollback of the application image works with the newer schema.

### 22.3 Observability
- Metrics (Micrometer to Prometheus): default HTTP and JVM metrics plus `jobs_fetched_total{source}`, `source_errors_total{source}`, `ai_calls_total{provider,outcome}`, `search_duration_seconds`, `tailor_runs_total{mode}`, `digest_emails_sent_total`, `login_total{outcome}`. RabbitMQ metrics come from its built-in Prometheus plugin (**VERIFY**).
- Grafana (monitoring profile) with provisioned dashboards: API latency and errors, search and job sources, AI providers, RabbitMQ queues and DLQ depth, JVM and containers.
- Prometheus alert rules (a file in the repo): service down, error rate above 5% for 5 minutes, DLQ depth above 0, disk above 80%, certificate expiring. Delivery of alerts (email through Grafana) is optional.
- Grafana and Prometheus are bound to localhost and reached with an SSH tunnel.

### 22.4 Backups and data
- Nightly `pg_dump` of every database, encrypted, copied off the VM (rclone to a free object storage; **VERIFY** the free option), 7 daily and 4 weekly copies kept. `restore.sh` restores them and a restore test is performed once and documented. Redis is cache only and needs no backup. RabbitMQ definitions are exported.

### 22.5 CI/CD
- On pull requests: build, unit and integration tests (Testcontainers), frontend tests and build, JaCoCo gate, CodeQL, dependency review, gitleaks, Trivy.
- On merge to main: build multi-arch images (amd64 and arm64), tag with the commit SHA, push to GHCR. A deploy job protected by a GitHub Environment approval connects over SSH, runs `docker compose pull && up -d`, runs the smoke test, and rolls back to the previous tag if the smoke test fails.
- Secrets live in GitHub Environment secrets and the VM's `.env` (mode 600).

### 22.6 Environments and config
- `dev` (local Compose, `dev` Spring profile, MailHog, fake login) and `prod`. All configuration comes from environment variables (twelve-factor).

### 22.7 Documentation
- `README.md` (architecture diagram, run, deploy), `docs/runbook.md` (deploy, rollback, rotate secrets and JWT keys, restore a backup, replay a dead-letter queue, common incidents), `docs/auth.md`, `docs/privacy.md`, `docs/api.md` plus the generated OpenAPI file, and short architecture decision records in `docs/adr/`.

### 22.8 Testing
- Unit tests, integration tests (Testcontainers for Postgres, Redis and RabbitMQ), contract tests for the `/internal` APIs, an ownership matrix test for every endpoint that takes an id, authentication and CSRF tests, resilience tests (source or service down), and one smoke test run in CI against the Compose stack.

### 22.9 Capacity
- Designed for tens of users. The bottlenecks are free-tier AI and job API quotas, not CPU. VM size is at least 6 GB RAM. A global AI budget guard stops AI calls when providers are exhausted and falls back to the rule-based parser.
