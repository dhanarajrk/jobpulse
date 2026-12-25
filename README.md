# JobPulse

[![CI](https://github.com/dhanarajrk/jobpulse/actions/workflows/ci.yml/badge.svg)](https://github.com/dhanarajrk/jobpulse/actions/workflows/ci.yml)

Resume-based fresh job finder: sign in with Google, upload a resume, review the
parsed profile, and watch fresh jobs stream in from legal sources — each scored
against your skills, experience and location by deterministic code. Save a
search for a daily email digest, tailor your resume for one job with a single
click, and track applications until you hear back.

Java 21 · Spring Boot 3.5 · React 18 (JSX) + Tailwind · PostgreSQL · Redis ·
RabbitMQ · Docker Compose + Caddy

> **No public deployment** — there is no hosted demo link. Run it locally
> (below, ~5 minutes after the first image build); everything, including AI
> fallbacks and email digests, works on a laptop with no paid service.

## Demo flow (60 seconds)

![JobPulse demo: upload a resume, review parsed skills, see scored fresh jobs, get a daily digest](docs/demo.gif)

1. **Sign in** — Google in production; locally, the dev-profile login form
   (no Google keys needed).
2. **Upload a resume** (PDF/DOCX) — the file is deleted right after text
   extraction; an optional free-LLM chain parses it first, a rule-based parser
   is the fallback. Review and edit skills, titles, experience and education.
3. **Find jobs** — five sources are queried in parallel and results stream in
   over SSE as each source finishes, scored 0–100 with a per-job breakdown.
4. **Tailor resume for this job** (one click, one job) — an honest, one-page
   PDF/DOCX rewrite of your own bullets; or use the deterministic fallback
   when AI is off. See [Tailor agent](#tailor-agent).
5. **Mark applied** — the job and the resume you applied with land on the
   Applications page; move them through Waiting → Interviewing → Selected /
   Not selected.
6. **Saved searches** — a daily digest email (score ≥ 50 by default) built by
   notification-service over RabbitMQ; locally it lands in MailHog.

## Features

- **Live job fetch, no scraping** — public Greenhouse / Lever / Ashby boards
  plus the Adzuna and JSearch APIs, fetched in parallel with per-source
  timeouts, retries and caching. LinkedIn/Naukri/Indeed/Foundit are never
  scraped — the UI only generates deep-link searches on those portals.
- **Deterministic scoring (0–100)** — skills (50 pts), experience, title,
  location (your city/state/country, default India) and freshness. Generic
  titles like "Software Engineer 1" still rank when skills match. The LLM
  never ranks.
- **Optional AI, always with a fallback** — per-service provider chains
  (OpenRouter, Gemini, Groq, Cloudflare-backed endpoints; order configurable
  via `RESUME_AI_PROVIDERS` / `MATCHING_AI_PROVIDERS`). With `AI_ENABLED=false`
  or no keys, parsing and tailoring fall back to rule-based/deterministic
  code and the app still works end to end.
- **Click-triggered tailor agent** — runs only when you click one job's
  button; cached for 1 hour, rate-limited, contact details never sent to any
  AI provider. Downloads are one-page PDF/DOCX in a single-column format.
- **Saved searches + daily digest** — RabbitMQ carries the digest jobs;
  emails are delivered via SMTP (MailHog locally).
- **Application tracking** — mark applied from a job card (idempotent per
  job), track status on `/applications`; rows are purged on account deletion.

## Architecture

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
    RS -.optional.-> AI[(per-service AI provider chains)]
    JA -->|parallel fetch| SRC[(Greenhouse / Lever / Ashby boards<br/>Adzuna + JSearch APIs)]
    JA -->|REST| MS[matching-service<br/>stateless scoring + tailor]
    JA <--> RD[(Redis cache / SSE state)]
    MS -.optional, click-only.-> AI
    AU ==events, transactional outbox==> MQ{{RabbitMQ}}
    MQ ==> RS
    MQ ==> JA
    NS <==digest queues==> MQ
    NS -->|REST /internal| JA
    NS -->|SMTP| MAIL[(Email)]
```

| Service | Responsibility |
|---|---|
| `api-gateway` | Single entry point behind Caddy: JWT check, routing, CORS, rate limiting |
| `auth-service` | Google OIDC login, users, JWT in httpOnly cookies, account deletion |
| `resume-service` | Upload, text extraction, PII stripping, parsing, profile storage |
| `job-aggregator-service` | Search orchestration: fan-out, normalize, dedupe, cache, SSE stream, portal deep links |
| `matching-service` | Stateless deterministic scoring; click-triggered tailor agent |
| `notification-service` | Saved searches, daily digest email, unsubscribe, application tracking |
| `common` | Shared DTOs, security, skill catalog — a library, not a service |

PostgreSQL runs one database and user per service; Redis holds caches and
stream state; RabbitMQ is for events and background work only (anything a
user waits for is REST), with durable queues, idempotent consumers,
dead-letter queues, and `user.deleted` sent via a transactional outbox.

## Key design decisions

- **Ranking is deterministic code, never the LLM** — scores are reproducible
  and explainable per component (`ADR 0004` in `docs/adr/`).
- **AI is an optimisation, not a dependency** — every AI call has a
  rule-based/deterministic fallback, so the app runs on free tiers with no
  keys at all.
- **Privacy by construction** — PII (email, phone, address, personal links)
  is stripped before anything reaches an LLM; resume text is never logged;
  uploaded files are deleted after extraction; tailor contact details are
  added only when the file is rendered. See `docs/privacy.md`.
- **Legal sources only** — official APIs, public ATS endpoints and generated
  deep links; no scraping of LinkedIn/Naukri/Indeed/Foundit/Glassdoor.
- **Microservices behind one gateway**, each with its own database — the
  trade-offs and records behind this are in `docs/adr/`
  (gateway split, Google-only JWT cookies, RabbitMQ outbox, deterministic
  scoring, parser fallback, SHA-tagged GHCR deploys).

## Run locally (recommended)

Prerequisites: Docker with Compose and Node 22. (JDK 21 + Maven are only
needed to run the backend test suite — the services run in containers.)

```bash
cp .env.example deploy/.env        # any values locally; AI/Google/Adzuna/JSearch keys are optional
# PowerShell: Copy-Item .env.example deploy/.env

# JWT keypair the dev stack mounts (skip if deploy/jwt-keys/*.pem already exist):
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out deploy/jwt-keys/private.pem
openssl rsa -pubout -in deploy/jwt-keys/private.pem -out deploy/jwt-keys/public.pem

docker compose -f deploy/docker-compose.yml -f deploy/docker-compose.dev.yml up -d   # from repo root

cp web/.env.example web/.env       # then set VITE_DEV_LOGIN=true in web/.env (local only)
cd web && npm ci && npm run dev    # http://localhost:5173 (proxies /api + /dev to the gateway)
```

Local endpoints:

- **App:** http://localhost:5173 — sign in with the dev-account form on the
  login page, or open http://localhost:5173/dev/login directly (dev profile
  only; never present in production).
- **Gateway:** http://localhost:8080 · **MailHog** (digest email):
  http://localhost:8025 · **RabbitMQ management:** http://localhost:15672
- The dev override also publishes Postgres/Redis ports and puts Caddy on
  18080/18443. **Never use it in production.**

Works with zero secrets: no Google keys (dev login), no AI keys (rule-based
parser + deterministic tailor fallback), no Adzuna/JSearch keys (the three
public ATS board sources still return jobs).

## Production

The same Compose stack runs behind Caddy HTTPS on a VM: only ports 80/443
are published publicly (Prometheus/Grafana bind to localhost under the
`monitoring` profile, reached via SSH tunnel). Routine deploys go through
GitHub Actions (`.github/workflows/deploy.yml`): merging to `main` builds
multi-arch GHCR images tagged with the commit SHA; after an Environment
approval, `deploy/scripts/deploy.sh` deploys them with a smoke test and
automatic rollback. Full setup: `docs/deploy.md`; operations (rollback, DLQ
replay, secret rotation, backup restore): `docs/runbook.md`.

Because there is no hosted instance, production is verified by CI and the
compose hardening checks below rather than a live URL.

## Tailor agent

Enabled by default (`VITE_FEATURE_TAILOR=true` in `web/.env.example`; the VM
deploy script passes it to the web build too). It runs **only** when you
click "Tailor resume for this job" on one job card — never automatically, in
the background, or in bulk — and only one job at a time.

- **Cost controls:** Redis-cached for 1 hour per profile+job (a repeat click
  costs no AI call), explicit Regenerate button, gateway limit of
  10 runs/user/hour. At most 5 tool iterations, 2 revisions, a token budget
  and a 30 s timeout; it stops early at an estimated 80% ATS match.
- **Tools (read-only, request data only):** `get_job_description`,
  `get_candidate_profile`, `get_score_breakdown`,
  `find_resume_evidence(keyword)`, `check_keyword_match(draft)` — also shown
  as the panel's "How I decided" list.
- **Guardrails:** the model may only rewrite your real bullets and must never
  invent employers, titles, dates, tools or numbers. Afterwards the server
  validates the output (one retry), restores titles/companies/dates from
  your profile, drops skills without evidence, caps bullets and keyword
  repetition, clamps the rating to the deterministic score ±1.5, and computes
  the verdict (≥7 Apply, 5–6.5 Apply with changes, <5 Skip) — never the
  model. The ATS % is the app's own estimate, not Jobscan/Resume Worded.
- **Output:** always one page, single column (Summary → Skills → Experience
  → Projects → Education), PDF or DOCX, named `{First}_{Last}_Resume.pdf`.
  If contact details are missing, the panel asks for them first and saves
  them to the profile — they are rendered locally and never sent to AI.
- **Fallback:** with AI disabled, unavailable or over budget, the endpoint
  returns a deterministic version (your wording, matched skills first,
  rating = score/10) labelled "basic version (AI unavailable)"; downloads
  still work. Panel edits save via `PUT /api/tailored/{tailorId}`.

## Tests and quality

```bash
mvn -B verify        # backend: unit + Testcontainers integration tests, JaCoCo 70% line gate
cd web && npm test   # frontend (Vitest + Testing Library)
cd web && npm run build
python deploy/scripts/scan-compose.py   # production-compose hardening checks
```

CI (`.github/workflows/ci.yml`) runs the same on every PR: backend tests
with the JaCoCo gate, frontend tests/build, CodeQL, dependency review,
gitleaks, and a Trivy scan of every service image. Every external call has a
timeout, retry and circuit breaker (Resilience4j); every protected endpoint
requires a valid JWT and an owner check (404 for other users' resources).

## Project structure

```
api-gateway/            auth-service/        resume-service/
job-aggregator-service/ matching-service/    notification-service/
common/                 shared DTOs/security/skill catalog (library)
web/                    React SPA (JS, Tailwind, React Router)
deploy/                 Compose, Caddy, Prometheus/Grafana, scripts
docs/                   SYSTEM_DESIGN.md · adr/ · deploy.md · runbook.md · api.md
```

## Docs

- `docs/SYSTEM_DESIGN.md` — how it fits together and why
- `docs/deploy.md` — production deployment, backups, monitoring
- `docs/runbook.md` — deploy/rollback, DLQ replay, secret rotation, restore
- `docs/api.md` — external APIs (AI providers, job sources) and the REST API;
  generated OpenAPI specs in `docs/openapi/`
- `docs/privacy.md` — privacy policy (same text as the in-app `/privacy` page)
- `docs/acceptance.md` — acceptance-criteria walkthrough
- `docs/adr/` — architecture decision records

## Known limitations

- **Not publicly hosted** — running it needs Docker (and, for production, a
  VM with a domain); there is no click-and-try demo URL.
- **Free-tier AI is best-effort** — provider rate limits trigger the
  deterministic fallbacks by design; JSearch/Adzuna need keys (and have
  quotas) for those two sources.
- **Cold searches can be slow** — public ATS boards are fetched live;
  results stream in per source, and repeat searches hit the cache.
