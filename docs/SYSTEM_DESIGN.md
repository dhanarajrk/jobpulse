# System Design: Resume-Based Fresh Job Finder (v3, production-ready)

Companion to `JOB_FINDER_SPEC.md`. The spec says **what** to build; this explains **how it fits together and why**. Where they disagree, the spec wins.

---

## 1. Design Drivers

| # | Driver | Consequence |
|---|---|---|
| D1 | **Freshness** | Fetch live per search; short cache TTL; filter by posted date |
| D2 | **Legality** | Only official APIs, public ATS endpoints, deep links. No scraping |
| D3 | **Zero cost** | Open source plus free tiers; app works with no AI key |
| D4 | **Resume value** | Real Spring Boot microservices, resilience, Docker, one small agent |
| D5 | **Explainability** | Deterministic scoring; the LLM never ranks |
| D6 | **Privacy** | Strip PII before any LLM call; delete uploads immediately |
| D7 | **Lean** | Nothing added unless a driver above needs it |
| D8 | **Multi-user and trusted** | Google login, per-user data, ownership checks, account deletion |
| D9 | **Operable** | HTTPS, hardening, monitoring, backups, CI/CD and a runbook, on free tools |

## 2. Architecture

```mermaid
flowchart LR
    UI[React SPA] -->|HTTPS| CD[Caddy]
    CD -->|REST + SSE| GW[API Gateway]
    GW --> AU[auth-service]
    GW --> RS[resume-service]
    GW --> JA[job-aggregator-service]
    GW --> NS[notification-service]
    AU --> PA[(auth_db)]
    RS --> PR[(resume_db)]
    NS --> PN[(notify_db)]
    AU -.OIDC.-> G[(Google)]
    RS -.optional.-> AI[(AI chain - Groq, Cloudflare, OpenRouter, Gemini)]
    JA -->|parallel fetch| SRC[(Greenhouse / Lever / Adzuna)]
    JA -->|REST| MS[matching-service]
    JA <--> RD[(Redis)]
    MS -.Phase 2 optional.-> AI
    AU ==events==> MQ{{RabbitMQ}}
    MQ ==> RS
    MQ ==> JA
    NS <==digest queues==> MQ
    NS -->|REST /internal| JA
    NS -->|SMTP| MAIL[(Email)]
```

- **Caddy:** HTTPS, static frontend, reverse proxy.
- **api-gateway:** single entry point; JWT check, routing, CORS, rate limiting.
- **auth-service:** Google login, users, tokens, account deletion.
- **resume-service:** upload, extraction, PII stripping, parsing, profile storage.
- **job-aggregator-service:** orchestrates a search (fan-out, normalize, dedupe, cache, SSE).
- **matching-service:** stateless scoring; in Phase 2 also hosts the tailor agent.
- **notification-service:** saved searches, daily digest, email.

### 2.0 Login and account deletion

```mermaid
sequenceDiagram
    participant U as Browser
    participant A as auth-service
    participant G as Google
    participant Q as RabbitMQ
    U->>A: GET /api/auth/login/google
    A-->>U: redirect to Google (PKCE)
    U->>G: sign in
    G-->>U: redirect with code
    U->>A: /api/auth/callback/google
    A->>G: exchange code, verify ID token
    A->>A: upsert user by sub, issue tokens
    A-->>U: httpOnly cookies, redirect to app
    Note over U,A: later: DELETE /api/me
    A->>A: delete user + write outbox event (one transaction)
    A->>Q: relay publishes user.deleted
    Q-->>A: confirm
    Note over Q: resume, notification and aggregator each purge their data
```

### 2.4 Daily digest

```mermaid
sequenceDiagram
    participant S as Scheduler
    participant Q as RabbitMQ
    participant W as Digest worker
    participant J as job-aggregator
    participant M as Mailer
    S->>Q: digest.requested per saved search
    Q->>W: deliver
    W->>J: POST /internal/searches/run (last 1 day)
    J-->>W: scored jobs
    W->>W: filter score, drop already sent, top 10
    W->>Q: email.send
    Q->>M: deliver
    M->>M: send SMTP, record digest_log
    Note over Q: failures retry 3 times then go to the DLQ
```

### 2.1 Resume to profile

```mermaid
sequenceDiagram
    participant U as User
    participant R as resume-service
    participant AI as AI chain (optional)
    U->>R: POST /api/resumes (file)
    R->>R: validate magic bytes, extract text, delete file
    alt AI enabled and available
        R->>R: strip PII (keep city, state, country)
        R->>AI: parse prompt
        AI-->>R: profile (validated, retried)
    end
    R->>R: if no valid AI profile, rule-based parse
    R->>R: add dictionary skills the LLM missed, save
    R-->>U: profile for editing
```

### 2.2 Live search

```mermaid
sequenceDiagram
    participant U as UI
    participant JA as job-aggregator
    participant S as Sources
    participant M as matching-service
    U->>JA: POST /searches -> searchId
    U->>JA: GET /searches/{id}/stream (SSE)
    par each source (virtual threads)
        JA->>S: fetch (timeout, retry, breaker)
        JA->>JA: normalize, freshness filter, dedupe
        JA->>M: batch score
        JA-->>U: SSE "jobs" batch
    end
    JA-->>U: SSE "done"
```

### 2.3 Tailor agent (Phase 2, only on a button click)

```mermaid
sequenceDiagram
    participant U as User
    participant JA as job-aggregator
    participant R as resume-service
    participant M as matching-service (agent)
    participant L as LLM chain
    U->>JA: click "Tailor resume for this job"
    JA->>JA: cache hit? return it (no AI call)
    JA->>R: profile (llm view, no contact)
    JA->>M: /internal/tailor {profile, job, scoreBreakdown}
    loop max 5 tool steps
        M->>L: messages + tool definitions
        L-->>M: tool call (find_resume_evidence / check_keyword_match)
        M->>M: run tool on request data only
    end
    L-->>M: draft resume JSON
    M->>M: validate, clamp rating, restore titles and dates, drop invented skills, recompute keyword match
    M-->>JA: tailored resume
    JA-->>U: result (cached 1 hour)
    U->>JA: Download PDF or DOCX
    JA->>R: profile (full view, with contact)
    JA->>JA: render one-page resume (no AI)
    JA-->>U: FirstName_LastName_Resume.pdf
```

## 3. Decisions and Reasons

### 3.1 Architecture

| Decision | Reason | Rejected |
|---|---|---|
| Modular monolith first, then split | Boundaries are guesses until the domain is clear; avoids debugging distribution and domain at once | Microservices on day one |
| 5 services plus a gateway | Each has a distinct reason: auth (identity and secrets), resume (PII and parsing), aggregator (I/O fan-out), matching (CPU, stateless), notification (scheduled background work). Enough to demonstrate microservices honestly | Many nano-services |
| matching-service stateless and separate | Pure, testable, independently scalable; natural home for the Phase 2 agent | Scoring inside the aggregator |
| REST for requests, RabbitMQ for events and background work | A user waiting for a search or upload needs an immediate answer (REST). Account deletion must reach several services reliably and the digest is background work with retries (RabbitMQ). Using each where it fits is the point | RabbitMQ for everything (hides latency and errors); REST for everything (a down service loses deletions); gRPC; Kafka (too heavy) |
| Transactional outbox for `user.deleted` | The deletion and the event commit together, so a broker outage cannot lose a deletion | Publishing after commit (can lose the event) |
| At-least-once delivery with idempotent consumers | Exactly-once is not available; duplicates are harmless when consumers record message ids | Assuming no redelivery |
| Dead-letter queues with a replay procedure | Poison messages stop blocking and stay inspectable | Infinite retries; dropping |
| SSE to the browser | One-way server-to-client stream; plain HTTP, auto-reconnect | WebSocket (bidirectional not needed); polling (slower first result) |

### 3.2 Data

| Decision | Reason | Rejected |
|---|---|---|
| PostgreSQL, one database and user per service | Database-per-service is the microservice rule; least privilege limits the damage of a leaked credential; `jsonb` holds the flexible profile | One shared database (couples services); MongoDB (no new skill) |
| Redis for cache, search state, rate limits | Cheap to recompute, expensive to refetch under quotas; TTL matches freshness | In-process cache (lost on restart, not shared) |
| Profiles kept until the user deletes them; files never stored; full account deletion | Logged-in users expect their data to persist; they stay in control | Keeping resume files; 24 h expiry (made sense only without login) |

### 3.3 Job sourcing

| Decision | Reason |
|---|---|
| Greenhouse and Lever public endpoints as the core | Official, free, unauthenticated, updated the moment a company posts |
| One keyed API (Adzuna) for breadth | Reaches companies outside the slug list; optional and independently failable |
| Deep links for the big portals | Users still want them; links give live results without scraping |
| `JobSource` interface | New sources are one class; one failure never breaks a search |
| Other APIs deferred | Each adds keys, quotas and mapping work for modest gain |
| Country-scoped results (default India), with the user's state and cities ranked higher | The user wants local jobs; resolving each job's location keeps other countries out while nearby cities come first | Worldwide results; a hard filter to one city |
| Relevance by skills and experience, not by title | Many good roles carry generic titles such as Software Engineer 1; skill overlap and the experience gate decide, with a generic-title allowance | Title-only matching |
| Freshness weighted 10 points and a Refresh button that bypasses the cache | The user wants the newest jobs; the 15-minute cache otherwise protects quotas | Always-live fetches that burn free-tier limits |

### 3.4 AI usage

| Decision | Reason | Rejected |
|---|---|---|
| App works with no AI | Zero cost, no outage dependency, deterministic tests | AI as a hard dependency |
| LLM first when available, rule-based parser as the fallback | The LLM handles messy resumes best; the local dictionary pass and the rule-based parser mean the app never depends on AI | LLM-only parsing; three AI providers |
| Provider chain: Groq, Cloudflare Workers AI, OpenRouter, then Gemini, then the rule-based parser | The author prefers these models first. Free tiers rate-limit often, so a failing provider falls through to the next and the deterministic parser is the last line of defense. Two classes cover all four (OpenAI-compatible and Gemini). A 15 s total budget keeps a slow chain from stalling the upload | A single provider; one class per provider |
| Deterministic ranking | Same input gives same score; explainable and unit-testable | LLM ranking: costly, slow, unexplainable |
| PII stripped, prompt-injection rule | Free tiers may use inputs; resumes and job posts are untrusted text | Sending raw text |

### 3.5 Phase 2 tailor agent

| Decision | Reason |
|---|---|
| Runs only on a button click for one job, with a 1 hour cache, a 10 runs per hour limit and an explicit Regenerate | Tokens are spent only on jobs the user wants to apply to; repeat clicks cost nothing |
| Layout, ordering, keyword counting, file naming and PDF and DOCX rendering are code, not AI | Free, deterministic and testable; the model only writes the summary and rewrites the candidate's real bullets |
| Format 4 (chronological, one page, single column, sans-serif) enforced by the renderer | Plain reading order is what ATS parsers handle best; a test extracts the PDF text (the "Notepad test") to prove it |
| Exact posting title in the headline; real titles, companies and dates restored by the server | Mirrors the posting for keyword matching without misrepresenting employment history |
| Internal keyword match (goal 80%) split into `addable` and `notInProfile` | A measurable target that stays honest: only skills with evidence are added. It approximates third-party scanners and is not their score |
| Numbers-first ordering in code and `metricSuggestions` prompts instead of invented numbers | Numbers help, but made-up metrics are fabrication |
| Contact details stored in the profile and never sent to any AI provider (the `llm` view) | The PDF needs them, the model does not |
| Five read-only tools including a deterministic `check_keyword_match` | No database, internet or write access, and the agent loops against a real measurement |
| Max 5 tool steps, 2 revisions, token budget, 30 s timeout | Free-tier friendly and predictable |
| Rating clamped to the deterministic score ± 1.5; verdict computed by the server | The number stays explainable |
| Deterministic fallback still produces the one-page PDF | The feature works with no AI |
| `toolTrace` shown in the UI | Makes the agent's reasoning visible, which also demos well |
| Spring AI, using only tool-calling-capable providers from the chain | Keeps the agent inside the Spring Boot stack; each provider carries a `supports-tools` flag |

### 3.5a Authentication and authorization

| Decision | Reason | Rejected |
|---|---|---|
| Google login only, server-side authorization code with PKCE | No passwords to store or leak; the secret stays on the server; free | Password login; Keycloak (heavy); Google JavaScript SDK (tokens in the browser) |
| Our own short-lived RS256 JWT plus rotating refresh token | Services validate locally with a public key, so no call per request; rotation and reuse detection limit stolen tokens | Server sessions in Redis (every service needs Redis); long-lived JWT |
| httpOnly, Secure, SameSite cookies, with an `X-Requested-By` header and Origin check | JavaScript cannot read the tokens (XSS), and cross-site requests fail (CSRF) | localStorage tokens |
| Ownership by `owner_id` on every resource, 404 on mismatch | Prevents reading other users' data and does not reveal that it exists | 403 responses (leak existence) |
| `OwnerResolver` seam from task A1 | Auth can be added later without touching business code | Reading cookies in controllers |

### 3.6 Resilience and operations

| Decision | Reason |
|---|---|
| Resilience4j on every outbound call | Free APIs are the least reliable part; breakers protect quotas |
| Partial results over errors | Value is "best available jobs now" |
| Gateway rate limits | Protect quotas and the VM |
| Actuator health groups, JSON logs with correlation ids, Micrometer to Prometheus, Grafana dashboards, alert rules | Six services need metrics to be operable; all open source and free; kept behind localhost and an SSH tunnel |
| Caddy with automatic HTTPS | Google login requires HTTPS; Caddy needs almost no configuration | Nginx plus certbot (more moving parts) |
| Container hardening, Trivy, CodeQL, gitleaks, Dependabot | Cheap, automated, and expected of production code | Manual review only |
| Encrypted nightly pg_dump copied off the VM, with a tested restore | A backup that was never restored is not a backup | No backups |
| One VM with Compose and an honest availability statement | Free budget; high availability is out of scope | Kubernetes |
| Compose on one VM; no Kubernetes, Eureka, Config Server | Matches the free budget; Compose DNS handles discovery; CI deploys over SSH with smoke test and rollback |
| Virtual threads for fan-out | Many parallel I/O calls with simple blocking code |

### 3.7 Frontend

| Decision | Reason |
|---|---|
| React + Vite in JavaScript | Familiar to the author; the Java backend is the showpiece, so effort goes there |
| Tailwind CSS, no component or state libraries | Utility classes are quick to write and avoid a custom stylesheet to maintain |
| Editable profile before search | Fixes parse mistakes and gives the user control |
| Login screen, route guard, silent refresh, tokens only in cookies | Standard secure SPA pattern |

## 4. Failure Modes

| Failure | Behavior |
|---|---|
| A job source fails or times out | `source_error` event; others continue; breaker opens after repeated failures |
| AI unavailable or invalid output | Rule-based profile used (parsing); deterministic advice (Phase 2) |
| matching-service down | Aggregator returns unscored jobs sorted by date, flagged "ranking unavailable" |
| RabbitMQ down | Uploads, searches and tailoring unaffected; deletion events wait in the outbox; digests are delayed and resume later |
| Consumer crashes mid-message | Message is redelivered; idempotency prevents a duplicate email |
| Poison message | Retried 3 times, then dead-lettered; alert fires; replay after fixing |
| Email provider down or limit reached | Retry with backoff, then dead-letter; the app is unaffected |
| Google login down | Signed-in users continue until their refresh token expires; new logins wait |
| auth-service down | Valid access tokens still work (local validation); refresh and login fail until it returns |
| Redis down | Cache bypassed; searches slower but work; rate limiting fails open |
| Duplicate listings | Newest kept, company ATS link preferred |
| Missing posting date | "date unknown" badge, ranked lower |

## 5. Security and Privacy

- Google login with PKCE; our JWTs and rotating refresh tokens live in httpOnly cookies; every resource has an owner and mismatches return 404.
- Gateway handles JWT validation, CORS and rate limiting; `/internal/**` is never routed publicly and needs an internal key.
- HTTPS only, security headers, non-root read-only containers, per-service database users, scanned dependencies and images, secrets only in env files and GitHub secrets.
- Account deletion removes data from every service.
- Uploads validated by magic bytes, 5 MB cap, deleted right after extraction.
- Secrets only in environment variables; resume text never logged.
- Job HTML stripped to plain text; Apply links use `rel="noopener noreferrer"`.
- Agent tools are read-only over request data; tool results are treated as untrusted.
- Contact details are stored with the profile until the user deletes it, never included in any AI request, and used only when rendering the downloaded resume. Digest emails contain only job information.

## 6. Trade-offs Accepted

| Trade-off | Why acceptable |
|---|---|
| ATS coverage limited to a company list | Highest freshness and legality; Adzuna and deep links broaden reach |
| No LinkedIn or Naukri data in the app | Scraping breaks their terms |
| Keyword matching misses synonyms | Alias dictionary covers common cases |
| Rule-based parsing is weaker than an LLM on messy resumes | It is only the fallback; users can also edit the profile |
| One VM, no high availability | Free budget; production-standard for a small deployment, honest about the limit |
| Free email and AI tiers | Quotas cap usage; the app degrades gracefully (rule-based parser, delayed digests) |
| Six services is heavy for this size | The main goal is to demonstrate Spring Boot microservices; the cost is VM memory and operations effort |
| Google is the only login | Simplest secure option; users without a Google account cannot sign in |

## 7. Possible Later Additions (not in plan)

An application tracker, more job APIs, embeddings as an extra score component, distributed tracing, more login providers, push or Telegram notifications, TypeScript, high availability.
