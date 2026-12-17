# JobPulse — Interview Preparation Guide (v1)

> **One-line pitch:** Upload a resume once, get fresh matching jobs streamed with an explainable score, track applications, receive a daily digest, and optionally tailor a truthful one-page resume for a single job with one click.
>
> **Demo posture:** run locally. Do not present this as a free-tier hosted production service.

---

## 1. The 30-second pitch and 60-second demo

### 30-second pitch

JobPulse is a Spring Boot microservices application that turns a candidate's resume into a reusable profile, fetches fresh jobs only from legal APIs and public ATS endpoints, scores them deterministically, and streams explainable results to a React UI. It also supports saved-search email digests, application tracking, and a click-triggered tailor agent that rewrites only evidenced resume bullets into a one-page PDF/DOCX.

### 60-second demo script

1. Sign in with Google in production mode, or use the dev-only login locally.
2. Upload a sample PDF/DOCX resume; show the parsed profile and let the user review/edit it.
3. Run **Find jobs** — results stream in with scores and breakdowns instead of one long-blocking spinner.
4. Open one strong match; show matched/missing skills and the official apply/deep link.
5. Mark it as applied; show it on `/applications` with status tracking.
6. Optionally tailor that **one** job; download the generated one-page resume.
7. Save a search; point to the daily digest design and MailHog locally.

---

## 2. Architecture

### 2.1 System diagram (README-style)

This expands the README Mermaid diagram into labelled zones so an interviewer can follow *where a request goes*, *where state lives*, and *what is optional/background*.

```mermaid
flowchart LR
    subgraph Client["Client tier"]
        UI[React SPA<br/>Vite dev locally]
    end

    subgraph Edge["Edge tier"]
        CD[Caddy<br/>TLS / public 80+443 in prod]
        GW[API Gateway<br/>JWT check · routing · CORS<br/>rate limiting]
    end

    subgraph Services["Backend services"]
        AU[auth-service<br/>Google OIDC login<br/>JWT in httpOnly cookies]
        RS[resume-service<br/>upload · extract · parse<br/>profile storage]
        JA[job-aggregator-service<br/>fan-out · normalize · dedupe<br/>cache · SSE stream]
        MS[matching-service<br/>deterministic scoring<br/>click-only tailor agent]
        NS[notification-service<br/>saved searches · digest<br/>application tracking]
    end

    subgraph Data["State"]
        PA[(auth_db)]
        PR[(resume_db)]
        JA_DB[(aggregator/search state)]
        MS_DB[(matching state)]
        PN[(notify_db)]
        RD[(Redis<br/>source cache · tailor cache · stream state)]
    end

    subgraph Async["Async messaging"]
        MQ{{RabbitMQ<br/>durable queues · DLQ}}
        OUTBOX[(Transactional outbox<br/>user.deleted)]
    end

    subgraph External["External systems"]
        G[(Google<br/>OIDC identity)]
        SRC[(Legal job sources<br/>Greenhouse · Lever · Ashby<br/>Adzuna API · JSearch API)]
        AI[(Optional LLM providers<br/>provider chains with fallback)]
        MAIL[(SMTP / MailHog<br/>digest email)]
    end

    subgraph Ops["Optional observability"]
        PROM[(Prometheus<br/>metrics scrape)]
        GRAF[(Grafana<br/>dashboards)]
    end

    UI -->|HTTPS| CD
    CD -->|REST + SSE| GW
    GW --> AU
    GW --> RS
    GW --> JA
    GW --> NS

    AU --> PA
    RS --> PR
    JA --> JA_DB
    MS --> MS_DB
    NS --> PN
    JA <--> RD
    MS <--> RD

    AU -. OIDC .-> G
    RS -. optional, PII-stripped .-> AI
    MS -. optional, click-only .-> AI
    JA -->|parallel fetch| SRC
    JA -->|REST scoring| MS

    OUTBOX --> MQ
    MQ ==> RS
    MQ ==> JA
    MQ ==> NS
    NS -->|REST /internal search| JA
    NS -->|SMTP| MAIL

    AU -. metrics .-> PROM
    RS -. metrics .-> PROM
    JA -. metrics .-> PROM
    MS -. metrics .-> PROM
    NS -. metrics .-> PROM
    GW -. metrics .-> PROM
    PROM --> GRAF
```

### 2.2 How to read the diagram

| Zone | What it means | Interview line |
|---|---|---|
| Client tier | React SPA only; no business rules in the browser. | “The UI renders streams and state; scoring and truth live server-side.” |
| Edge tier | Caddy terminates public traffic; gateway is the single API entry point. | “One stable edge for routing, JWT checks, CORS, and abuse controls.” |
| Backend services | Six deployable services plus `common` library. | “Boundaries follow failure modes: identity, parsing, sourcing, matching, notification.” |
| State | PostgreSQL per service; Redis for caches/stream state. | “Per-service DB ownership prevents accidental cross-service table coupling.” |
| Async messaging | RabbitMQ for events/background work only. | “If a user is waiting, use REST/SSE. If work can retry, use RabbitMQ.” |
| External systems | Google identity, legal job sources, optional AI, SMTP. | “Every external system is treated as unreliable and quota-limited.” |
| Observability | Prometheus/Grafana under monitoring profile. | “Nice for production credibility; not required for the core demo.” |

### 2.3 Service responsibilities

| Service | Responsibility | Key detail to mention |
|---|---|---|
| `api-gateway` | Single entry point behind Caddy: JWT check, routing, CORS, rate limiting | Tailor runs are limited to **10/user/hour** at the edge. |
| `auth-service` | Google OIDC login, users, JWT in httpOnly cookies, account deletion | No passwords stored. Other users' resources return **404**. |
| `resume-service` | Upload, text extraction, PII stripping, parsing, profile storage | Uploaded file is deleted after extraction; resume text is never logged. |
| `job-aggregator-service` | Search orchestration: fan-out, normalize, dedupe, cache, SSE stream, portal deep links | Parallel source fetch; one slow source must not sink the search. |
| `matching-service` | Stateless deterministic scoring; click-triggered tailor agent | Ranking is code-owned and explainable; LLM never ranks. |
| `notification-service` | Saved searches, daily digest email, unsubscribe, application tracking | Digest excludes Adzuna to protect quota. |
| `common` | Shared DTOs, security helpers, skill catalog | A library, not another deployable microservice. |

### 2.4 Search flow — trace one request end to end

```mermaid
sequenceDiagram
    actor User
    participant UI as React UI
    participant GW as API Gateway
    participant RS as resume-service
    participant JA as job-aggregator-service
    participant SRC as Legal job sources
    participant MS as matching-service
    participant RD as Redis

    User->>UI: Review profile, click Find jobs
    UI->>GW: POST search (JWT cookie)
    GW->>JA: Forward authenticated search
    JA->>RS: Get candidate profile / skills / locations
    RS-->>JA: Profile snapshot
    JA->>RD: Check source-result cache
    alt cache miss
        JA->>SRC: Parallel fetch (Greenhouse, Lever, Ashby, Adzuna*, JSearch)
        SRC-->>JA: Raw listings
        JA->>JA: Normalize + dedupe
        JA->>RD: Store cached source results
    else cache hit
        RD-->>JA: Cached listings
    end
    JA->>MS: Score normalized jobs vs profile
    MS-->>JA: Score + explainable breakdown
    JA-->>UI: SSE stream: ranked jobs as batches arrive
    UI-->>User: Job cards with score, matched skills, apply link
```

\* Adzuna is interactive-search only in this design: **one request per search**, 24-hour Redis cache, scope-aware `where`/`distance`, and no retry on quota/429.

**Trace example to say out loud:** “Bangalore Java profile → aggregator fan-out → Adzuna/Greenhouse/Lever/Ashby/JSearch → normalize/dedupe → deterministic score (skills are 50% of the score) → SSE batches to React → user clicks official apply link → optionally marks applied.”

### 2.5 Upload and parsing flow

```mermaid
flowchart TD
    A[User uploads PDF/DOCX] --> B[resume-service extracts text<br/>PDFBox / POI]
    B --> C[Delete uploaded file immediately]
    C --> D[Strip PII before any AI call<br/>email · phone · address · personal links]
    D --> E{AI enabled<br/>and a provider succeeds?}
    E -- Yes --> F[Resume AI provider chain<br/>openrouter → gemini-lite → groq → gemini]
    E -- No / failure --> G[Rule-based parser fallback]
    F --> H[Validate + normalize profile]
    G --> H
    H --> I[(Store profile + version)]
    I --> J[User reviews / edits profile in UI]
```

**Interview point:** AI is an optimisation, not a dependency. The app must still work with `AI_ENABLED=false` or no keys.

### 2.6 Auth and ownership

```mermaid
sequenceDiagram
    actor User
    participant UI as React SPA
    participant GW as API Gateway
    participant AU as auth-service
    participant G as Google OIDC

    User->>UI: Sign in with Google
    UI->>AU: Start OAuth2/OIDC login
    AU->>G: Redirect / OIDC handshake
    G-->>AU: Verified identity
    AU-->>UI: JWT in httpOnly cookie
    UI->>GW: Protected API call + cookie
    GW->>GW: Validate JWT, resolve owner
    alt resource belongs to caller
        GW-->>UI: Resource
    else resource belongs to someone else / missing
        GW-->>UI: 404
    end
```

Why **404** instead of 403 for another user's resource? It avoids confirming that the resource exists.

### 2.7 Saved searches, digest, and events

```mermaid
flowchart TD
    A[User saves a search] --> B[(notify_db<br/>saved search)]
    B --> C[Daily digest run]
    C --> D[notification-service<br/>calls aggregator /internal]
    D --> E{Source set}
    E --> F[Greenhouse · Lever · Ashby · JSearch]
    E -. excluded .-> X[Adzuna<br/>protect 25-request free quota]
    F --> G[Deterministic scoring]
    G --> H{Score >= 50?}
    H -- Yes --> I[Send digest email via SMTP<br/>MailHog locally]
    H -- No --> J[No email for weak matches]

    K[Account deletion in auth-service] --> L[Same DB transaction:<br/>delete data + write outbox event]
    L --> M[(Outbox)]
    M --> N{{RabbitMQ<br/>user.deleted}}
    N --> O[resume-service cleanup consumer]
    N --> P[job-aggregator cleanup consumer]
    N --> Q[notification cleanup consumer]
```

**RabbitMQ vocabulary to use precisely:**

| Term | Say this |
|---|---|
| Durable | Messages/queues survive broker restart until processed. |
| Idempotent consumer | Redelivery is safe; processing twice converges to the same outcome. |
| DLQ | Poison/repeatedly failing messages are parked for inspection, not lost or looped forever. |
| Transactional outbox | Business change + event are written in one DB transaction, so “committed but event lost” cannot happen for `user.deleted`. |

### 2.8 Tailor agent flow

```mermaid
flowchart TD
    A[User clicks<br/>Tailor resume for this job] --> B{Gateway rate limit<br/>10 runs / user / hour}
    B -- over limit --> B1[429]
    B -- allowed --> C{Redis cache hit?<br/>owner + profile hash + job}
    C -- Yes --> D[Return cached tailor result<br/>1 hour]
    C -- No --> E[Read-only tools fetch evidence<br/>job description · profile<br/>score breakdown · resume evidence · keyword match]
    E --> F{AI provider succeeds?}
    F -- Yes --> G[LLM rewrites only real,<br/>evidenced bullets]
    F -- No --> H[Deterministic fallback]
    G --> I[Server validation]
    H --> I
    I --> J[Restore titles / companies / dates<br/>Drop unsupported skills<br/>Cap bullets · clamp rating · recompute ATS]
    J --> K[Render one-page PDF/DOCX]
    K --> L[User downloads tailored resume]
```

**One sentence that covers the safety model:** “The LLM proposes language; deterministic server code owns truth, ranking, verdict, and layout constraints.”

### 2.9 Deployment flow

```mermaid
flowchart LR
    A[Merge to main] --> B[GitHub Actions CI<br/>tests · JaCoCo gate · scans]
    B --> C[Build multi-arch images<br/>tagged by commit SHA]
    C --> D[Push to GHCR]
    D --> E{Environment<br/>approval}
    E -- approved --> F[deploy/scripts/deploy.sh]
    F --> G[Docker Compose deploy]
    G --> H[Smoke checks]
    H -- healthy --> I[Caddy serves public 80/443]
    H -- unhealthy --> J[Rollback]
    G -. monitoring profile .-> K[Prometheus → Grafana<br/>private/localhost-bound]
```

### 2.10 Architecture trade-offs (likely follow-ups)

| Decision | Why | Cost / alternative |
|---|---|---|
| Microservices behind one gateway | Separate failure domains for identity, parsing, sourcing, matching, notification | More ops complexity than a monolith; needs disciplined contracts |
| Stage A single module → Stage B split | Prove the product flow first, then split boundaries | Early simplicity, later distributed-system overhead |
| SSE for search | One-way incremental results over plain HTTP | Not for bidirectional chat; clients must handle stream reconnect/state |
| Deterministic scoring | Reproducible, explainable, cheap, provider-independent | Keyword/rule limits; needs evaluation fixtures to improve |
| Per-service PostgreSQL | Ownership + least-privilege DB users | No easy cross-service joins; use IDs/events |
| Redis caching | Repeat searches and tailor-cache hits are cheap/free | Cache invalidation/TTL design matters |
| RabbitMQ only for background work | Interactive latency stays on REST/SSE; retries survive deploys | Eventual consistency for async flows |
| Prometheus/Grafana optional profile | Production observability without demo fragility | Extra resources; disable on constrained machines |

---

## 3. Deep dives

### 3.1 Legal job sources only

JobPulse uses official APIs, public ATS endpoints, and generated deep links:

- Greenhouse, Lever, Ashby public boards
- Adzuna API
- JSearch API

It does **not** scrape LinkedIn, Naukri, Indeed, Foundit, or Glassdoor. Frame this as both a terms/compliance rule and a reliability rule: scraped pages break often and create legal risk.

### 3.2 Adzuna quota story (strong STAR example)

**Situation:** The Adzuna free quota available to the project owner was only 25 requests.

**Problem found by auditing official Adzuna docs:**

1. The code could loop over up to eight generated queries — up to eight API requests per search. An old test even asserted eight calls.
2. It sent `where` even for country-wide searches and omitted `distance`, while Adzuna expects a geocentre plus radius.
3. It mapped `contract_type=permanent` to “full-time,” conflating contract type with contract time.

**Fix:**

| Fix | Current behaviour |
|---|---|
| One request per interactive search | First generated query only; `results_per_page=50` |
| Scope-aware location | Country: no `where`/`distance`. City: location + distance 50. State: state/first location + distance 400 |
| Quota-safe failures | 429/quota is not retried and does not burn more quota |
| Caching | Redis source-result cache for 24 hours |
| Digest protection | Unattended digest excludes Adzuna |
| Type mapping | Prefer `contract_time`; otherwise pass through `contract_type` |

**Verification:** WireMock tests assert exactly one call, country-scope omission, state `distance=400`, `results_per_page=50`, and no retry after HTTP 429. One live request returned HTTP 200 with 33 Bangalore/Karnataka results.

**How to say it:** “I audited the provider contract, found the code could burn quota and over-restrict geography, then redesigned it around provider limits rather than hoping the free tier would absorb waste.”

### 3.3 Deterministic matching

Skills carry the largest weight (**50%**); experience level, title similarity, location, freshness, and related deterministic signals complete the score. The breakdown is shown to the user.

Why not LLM ranking?

- **Explainable:** candidate can see why a job ranked highly.
- **Reproducible:** same inputs → same score, regardless of model/provider mood.
- **Cheap:** ranking many jobs should not mean thousands of LLM calls.
- **Trustworthy:** an LLM cannot silently promote a weak match.

Location/seniority nuance: results are country-scoped by default (India in the demo context), with the candidate's state/cities ranked higher when provided. A generic title such as “Software Engineer 1” is acceptable when skills genuinely match.

### 3.4 Security and privacy

| Control | Implementation | Interview line |
|---|---|---|
| Auth | Google OAuth2/OIDC; JWT in httpOnly cookies | “No passwords; JavaScript cannot read the token.” |
| Authorization | JWT required; owner check; 404 for others' resources | “Prevents IDOR and existence leakage.” |
| Secrets | Environment variables only; never log provider URLs with keys | “Adzuna URLs contain `app_key`, so logs stay class-level/safe.” |
| Resume privacy | File deleted after extraction; text never logged; PII stripped before LLM | “Privacy by construction, not a README promise.” |
| AI boundary | Contact details never sent to AI; tool/output validation server-side | “Models operate inside code-owned constraints.” |
| Production hardening | HTTPS/Caddy, security headers, non-root containers, per-service DB users, only Caddy publishes public ports | “Checked by compose scan/CI, not just documented.” |

**Do not over-claim:** this is a production-minded portfolio/demo system, not a public multi-tenant SaaS with a compliance programme. Saying that clearly builds credibility.

### 3.5 Tailor-agent guardrails

| Risk | Control |
|---|---|
| Hallucinated experience | Rewrite only existing bullets; fetch evidence; drop unsupported skills |
| Fact drift | Server restores titles, companies, dates |
| Keyword stuffing | ATS recomputed deterministically; repeated keyword credit capped |
| Rating inflation | Model rating clamped near deterministic score; verdict computed server-side |
| Runaway cost/loops | Iteration/revision limits, token budget, timeout, gateway rate limit, cache |
| Bad PDF layout | Fixed one-page renderer; same structured content → PDF/DOCX |
| AI unavailable | Deterministic fallback still produces a usable document |

Tailor verdict bands: **7+ = Apply**, **5–6.5 = Apply with changes**, **below 5 = Skip** (computed/validated server-side, not trusted blindly from model text).

---

## 4. Testing, CI, deployment, observability

### Testing/CI facts you can defend

- **76 Java test files**; **10 frontend Vitest test files**.
- JaCoCo **70%** coverage gate in the Maven build.
- WireMock provider contract tests, including Adzuna request-count and no-retry-on-429 behaviour.
- CI includes backend verification, frontend tests/build, CodeQL, dependency review, gitleaks, and Trivy image scanning.
- `deploy/scripts/scan-compose.py` checks the deployment model (e.g. only Caddy publishes public ports).

### Local verification commands

```bash
mvn -q -B test        # backend tests (normal JDK 21 + Maven env)
mvn -B verify         # full backend verification + coverage gate
cd web && npm test    # frontend Vitest
cd web && npm run build
python deploy/scripts/scan-compose.py
```

> Windows workstation note: if Maven/JDK 21 are not on PATH locally, run backend tests through the project's Docker Maven image instead of fighting the host JDK.

### Resource sizing — honest answer

JobPulse runs multiple JVM services plus PostgreSQL, Redis, RabbitMQ, web, and optional monitoring. Do not promise comfortable operation on a tiny free instance. Say: “Containerize with limits, keep monitoring optional for constrained demos, and size for the sum of JVM services plus data infrastructure.”

### Prometheus and Grafana

| Question | Answer |
|---|---|
| Is Grafana the monitoring engine? | No. Prometheus scrapes/collects metrics; Grafana visualizes them. |
| Essential for the user demo? | No. Search/parsing/scoring/digest/tailoring work without dashboards. |
| Why include them? | Production operations credibility: health, HTTP/JVM/service signals. |
| How to demo? | Only if asked: show targets/one dashboard briefly, then return to user flow. |

---

## 5. Likely interview Q&A (short answers)

**Why microservices?**  
The concerns fail differently: Google identity, messy resume parsing, flaky external job sources, deterministic matching, and email/background work. The cost is operational complexity, so contracts and a gateway matter.

**Why SSE instead of polling/WebSockets?**  
Search results are one-way incremental server→client updates. SSE is simpler over HTTP and supports partial results while slow sources finish.

**What happens when one job source is down?**  
Timeout + selective retry + circuit breaker; healthy sources still return partial results. Adzuna quota/429 is not retried because retrying burns scarce quota.

**How do you prevent the tailor agent from lying?**  
Read-only evidence tools, rewrite-only-existing-bullets, server fact restoration, unsupported-skill removal, bullet caps, rating clamp, deterministic ATS recompute, fixed renderer.

**Why RabbitMQ if REST is simpler?**  
User-waiting work uses REST/SSE. RabbitMQ is for durable background work/events. The transactional outbox prevents lost `user.deleted` events.

**Why separate databases per service?**  
Ownership and least privilege. Trade-off: no cross-service joins; communicate by IDs/events/APIs.

**How would you scale it?**  
Scale stateless services horizontally, protect provider quotas with cache/breakers/budgets, scale Postgres carefully, and push digest/notification work to workers. External quotas are architecture constraints, not afterthoughts.

**How would you improve relevance?**  
Skill/title taxonomy and synonyms, seniority inference, location radius/travel logic, applied/skipped feedback, and labelled ranking evaluation sets before considering ML changes.

**Biggest limitations?**  
Not publicly hosted in the demo setup; free-tier AI is best-effort; cold searches can be slow; keyword matching is not full semantic understanding; portfolio-scale ops rather than enterprise SaaS scale.

**What next?**  
Fresh screenshots/recorded demo fallback, ranking evaluation fixtures, provider-quota dashboards/alerts, and offline-evaluated semantic enhancements only if they beat deterministic baselines.

---

## 6. Resume bullets you can defend

- Built JobPulse, a resume-based job finder using Java 21, Spring Boot microservices, React, PostgreSQL, Redis, and RabbitMQ, with Google OAuth2/OIDC and JWT httpOnly-cookie sessions.
- Aggregated fresh jobs from five legal sources — Greenhouse, Lever, Ashby, Adzuna, and JSearch — with normalization, dedupe, caching, timeouts, retries, and circuit breakers.
- Implemented deterministic, explainable candidate–job scoring and streamed ranked results to the UI via SSE.
- Added privacy-conscious resume parsing: PDF/DOCX extraction with immediate file deletion, PII stripping before LLM calls, provider-chain AI parsing, and rule-based fallback.
- Built a click-triggered tailor agent that rewrites only evidenced bullets into a one-page PDF/DOCX, with server-side fact restoration, unsupported-skill removal, rate limiting, caching, and deterministic ATS recomputation.
- Implemented saved searches with daily email digests and application tracking; background work uses durable RabbitMQ messaging, idempotent consumers, DLQ handling, and transactional outbox for user-deletion events.
- Audited the Adzuna API against official docs and reduced interactive search usage to one cached request per search, with scope-aware location parameters and quota-safe 429 handling.
- Added 76 Java test files and 10 frontend test files, a JaCoCo 70% coverage gate, WireMock provider contract tests, and CI scans with CodeQL, dependency review, gitleaks, and Trivy.
- Packaged with Docker Compose and Caddy; production deployment builds SHA-tagged multi-arch GHCR images with environment approval, smoke checks, and rollback support.

**Metric honesty:** do not invent users/traffic/latency/revenue. Defensible numbers: 5 sources, 6 deployable backend services + `common`, 76 backend test files, 10 frontend test files, JaCoCo 70% gate, 1 Adzuna request/search after the fix, 24-hour Adzuna cache, 10 tailor runs/user/hour.

---

## 7. Demo-day checklist and local endpoints

| Check | Typical local value |
|---|---|
| Web UI | `http://localhost:5173` (Vite proxies `/api` + `/dev` to gateway) |
| Gateway direct | `http://localhost:8080` |
| Caddy dev | `http://localhost:18080` / HTTPS dev `18443` |
| Dev login | `/dev/login` only under dev profile; login-page form needs `VITE_DEV_LOGIN=true` |
| MailHog | `http://localhost:8025` |
| RabbitMQ management | `http://localhost:15672` |

- Start the stack **before** the interview; confirm health.
- Keep one clean sample resume ready.
- Confirm MailHog opens for the digest proof.
- Do not burn Adzuna quota casually.
- Keep screenshots/short recording as fallback for external-source/AI flakiness.
- On a disk-tight Docker host: build serially and prune builder/images after builds.

---

## 8. Glossary

| Term | Say this |
|---|---|
| SSE | Server-Sent Events: one-way HTTP streaming from server to browser. |
| OIDC | OpenID Connect identity layer on OAuth2; Google proves who the user is. |
| JWT httpOnly cookie | Signed token JavaScript cannot read, reducing XSS token theft. |
| ATS | Applicant Tracking System keyword/evidence compatibility estimate. |
| Circuit breaker | Temporarily stop calling a failing dependency so failures degrade instead of cascade. |
| Idempotent consumer | Processing the same message again is safe. |
| DLQ | Dead-letter queue for repeatedly failing messages. |
| Transactional outbox | Write business change + outbound event in one DB transaction, then publish reliably. |
| Prometheus | Metrics collection/scraping. |
| Grafana | Dashboard/visualization over metrics. |

## 9. Source map

| File | Use for |
|---|---|
| `README.md` | Public pitch, demo flow, run-locally steps, limitations |
| `docs/SYSTEM_DESIGN.md` | Design rationale |
| `docs/api.md` | Provider/API notes, including Adzuna behaviour |
| `docs/privacy.md` | Privacy/PII handling |
| `docs/deploy.md`, `docs/runbook.md` | Deployment, operations, rollback, troubleshooting |
| `docs/adr/` | Architecture decision records |
| `docs/acceptance.md` | Acceptance/completeness checks |

---

**Closing line:** “JobPulse is not just an LLM that finds jobs. It is a production-minded matching system where legal data sources, deterministic ranking, privacy controls, resilience patterns, and tests make the AI features safe to add.”
