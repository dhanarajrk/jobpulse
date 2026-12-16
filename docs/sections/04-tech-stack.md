## 4. Tech Stack (fixed; do not substitute or add)

**Backend**
- Java 21, Spring Boot 3.x (latest stable 3.x), Maven (multi-module from Stage B)
- Spring Web, Validation, Data JPA, Actuator
- Spring Security: OAuth2 client (Google login, in auth-service) and OAuth2 resource server (JWT validation in every service and the gateway)
- Spring Cloud Gateway (Stage B)
- Spring AMQP for RabbitMQ (Stage B); Spring Mail for digests
- Resilience4j (circuit breaker, retry, rate limiter, time limiter)
- `RestClient` for HTTP calls (outbound and service to service)
- Micrometer with the Prometheus registry; JSON logs (**VERIFY** whether the chosen Spring Boot version has built-in structured logging; if not, add exactly one JSON log encoder)
- springdoc-openapi for API documentation
- Apache PDFBox (PDF text; Phase 2 also renders the tailored PDF), Apache POI (DOCX text; Phase 2 also renders the tailored DOCX)
- Jackson, virtual threads (`spring.threads.virtual.enabled=true`)
- Phase 2 only: Spring AI for tool calling (**VERIFY** current version, and support for OpenAI-compatible endpoints and Gemini; LangChain4j is the only accepted alternative)

**Data and messaging**
- PostgreSQL (one instance; one database and one database user per service), Redis (password protected), Flyway, RabbitMQ (management UI on the internal network only)

**Frontend**
- React 18 + Vite, **JavaScript (JSX)**, Tailwind CSS (**VERIFY** the current Tailwind setup for Vite in its docs), React Router, React state and context only
- Server-Sent Events via `EventSource` (same-origin cookies authenticate it)
- Vitest + React Testing Library

**Infra and DevOps**
- Docker and Docker Compose (service discovery via Compose DNS; the default profile runs the core system, the `monitoring` profile adds Prometheus and Grafana)
- Caddy: reverse proxy with automatic HTTPS, serves the built frontend, proxies `/api` to the gateway
- Prometheus and Grafana (monitoring profile)
- GitHub Actions (build, test, CodeQL, secret scan, dependency review, container scan with Trivy, multi-arch image build, push to GHCR, deploy over SSH), Dependabot
- Deployment: one free VM (Oracle Cloud Always Free ARM is recommended; at least 6 GB RAM for six JVMs plus datastores; images must be multi-arch) with Compose, plus a domain or free subdomain (**VERIFY** a free option such as DuckDNS) because Google login requires HTTPS redirect URIs in production

**Testing**
- JUnit 5, Mockito, Testcontainers (Postgres, Redis, RabbitMQ), WireMock, JaCoCo (70% line coverage gate on service and domain code), Vitest, and a smoke-test script run in CI against the Compose stack

**Explicitly NOT used (do not add):** TypeScript, Kafka, Zipkin or OpenTelemetry tracing, Eureka, Config Server, Kubernetes, a service mesh, any scraping tool, any state-management library, the Google JavaScript SDK, Keycloak or any external identity server, ClamAV. (An application tracker was added later as task D1 by owner request; see `docs/tasks/D1-application-tracking.md`.)
