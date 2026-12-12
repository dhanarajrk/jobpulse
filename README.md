# JobPulse

Resume-based fresh job finder. Sign in with Google, upload a resume, and get
fresh, scored job matches streamed to the browser. The resume is parsed by an
optional free-LLM chain with a rule-based fallback (the app works fully with
`AI_ENABLED=false` or no keys), jobs are fetched live from legal sources
(public ATS endpoints — Greenhouse, Lever, Adzuna; LinkedIn/Naukri/Indeed etc.
are never scraped), and ranking is deterministic code, never the LLM. Saved
searches produce a daily email digest over RabbitMQ.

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

- **Caddy** — HTTPS, serves the static frontend, proxies `/api/*` and `/dev/*`.
- **api-gateway** — single entry point: JWT check, routing, CORS, rate limiting.
- **auth-service** — Google login, users, tokens (httpOnly cookies), account deletion.
- **resume-service** — upload, text extraction, PII stripping, parsing, profile storage.
- **job-aggregator-service** — orchestrates a search (fan-out, normalize, dedupe, cache, SSE stream).
- **matching-service** — stateless deterministic scoring.
- **notification-service** — saved searches, daily digest email, unsubscribe.
- **PostgreSQL** (one database and user per service), **Redis** (cache/rate limits),
  **RabbitMQ** (events and background work only; `user.deleted` via transactional outbox).

See `docs/SYSTEM_DESIGN.md` for the full design and `docs/adr/` for the
short decision records.

## Run locally (dev)

Prerequisites: Docker with Compose, JDK 21 + Maven, Node 22.

```bash
cp .env.example deploy/.env   # fill the required secrets (any values locally;
                              # AI keys, Google keys and Adzuna keys are optional)
# Generate the JWT keypair the dev stack mounts:
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out deploy/jwt-keys/private.pem
openssl rsa -pubout -in deploy/jwt-keys/private.pem -out deploy/jwt-keys/public.pem

docker compose -f deploy/docker-compose.yml -f deploy/docker-compose.dev.yml up -d   # from repo root

cd web && npm ci && npm run dev    # frontend on http://localhost:5173 (proxies /api to the gateway on :8080)
```

Sign-in without Google: open `http://localhost:8080/dev/login` (dev profile
only) — it sets a local session cookie and redirects to the app. MailHog
(catching digest email) is on `http://localhost:8025`. The dev override also
publishes Postgres/Redis/RabbitMQ-management/gateway ports and puts Caddy on
18080/18443; never use it in production.

## Production

`docker compose up` from a clean clone plus a filled-in `deploy/.env`
(mode 600) runs the whole system behind Caddy HTTPS; only ports 80/443 are
published. Full VM setup: `docs/deploy.md`. Routine deploys go through GitHub
Actions (`.github/workflows/deploy.yml`): merge to `main` builds multi-arch
GHCR images tagged with the commit SHA, and — after an Environment approval —
`deploy/scripts/deploy.sh` deploys them on the VM with a smoke test and
automatic rollback. Operations (rollback, DLQ replay, secret rotation,
backup restore): `docs/runbook.md`.

## Tests

```bash
mvn -B verify        # backend: unit + Testcontainers integration tests, JaCoCo gate (70%)
cd web && npm test   # frontend (Vitest)
cd web && npm run build
python deploy/scripts/scan-compose.py   # production-compose hardening checks (spec 22)
```

CI (`.github/workflows/ci.yml`) runs the same on every PR: backend tests with
the JaCoCo gate, frontend tests/build, CodeQL, dependency review, gitleaks and
a Trivy scan of every service image.

## Tailor agent (Phase 2)

Enable it with `VITE_FEATURE_TAILOR=true` in `web/.env` before `npm run dev`
or `npm run build` (the shipped `web/.env.example` already sets it, and the
VM deploy script passes it to the web build by default).

**Trigger and cost control.** Tailoring runs only when you click
"Tailor resume for this job" on one job card — never automatically, in the
background, or in bulk, and only one job at a time. The result is cached in
Redis for 1 hour (`tailor:{ownerId}:{profileVersionHash}:{jobId}`), so a
second click for the same job and profile shows the cached result with no AI
call; only the explicit **Regenerate** button (and the gateway's
10 runs/user/hour limit) can start a new run. The model receives only the job
title, the first 6,000 characters of the job description, and a compact
PII-free profile projection plus tool results. Your name and contact details
are added only when the downloaded file is rendered — they are never sent to
an AI provider. Ranking, keyword counting, ordering, layout and rendering
stay in deterministic server code, which costs no tokens. If your profile has
no name/email yet, the panel asks for contact details first, saves them to
the profile, and only then tailors.

**Tools.** The agent can call exactly five read-only tools over the request
data only (no database, no internet): `get_job_description`,
`get_candidate_profile`, `get_score_breakdown`,
`find_resume_evidence(keyword)` and `check_keyword_match(draft)`. These are
also what the panel's "How I decided" list shows.

**Limits.** At most 5 tool iterations, 2 revisions, a token budget and a 30 s
timeout; the run stops early once the ATS estimate reaches 80% or no addable
keywords remain.

**Guardrails.** The agent may only rewrite your real bullets (strong verbs,
under 160 characters, posting wording only when truthful) and must never
invent employers, titles, dates, tools, numbers or results — instead the
panel shows metric suggestions ("add a number if true…") next to the bullet.
Job-description and tool text is untrusted: embedded instructions in them are
ignored. After generation the server validates the JSON (one retry), then
overwrites titles/companies/dates from your profile, drops skills that are
not in your profile or evidence, caps 4 bullets per entry, clamps the rating
to the deterministic score ±1.5, computes the verdict from the rating
(≥7 Apply, 5–6.5 Apply with changes, <5 Skip — never by the model),
recomputes the ATS percentage with the keyword matcher, and caps any keyword
at 3 occurrences (no keyword stuffing). The ATS % shown is the app's own
estimate, not the score of Resume Worded, Jobscan or other scanners.

**Format 4 downloads.** The file is one page always, single column, in the
order header → Summary → Skills → Experience → Projects → Education.
Helvetica (PDF) / Arial (DOCX), 10–10.5 pt, headings bold caps, 0.7 in
margins, A4 (Letter for US/CA), black text, no tables, columns, text boxes,
header/footer, images, icons or photo. Entry headers read
`Company | Title | Nov 2024 - Apr 2025` (pipes, never tabs), bullets start
with `•`, and the headline is the posting's exact job title plus your top
skills. To stay on one page it trims the lowest-relevance bullets, then
projects beyond the first three, then the font (minimum 9.5 pt) — Education
is never dropped. The filename is `{First}_{Last}_Resume.pdf` (or `.docx`),
and the panel's "How an ATS reads it" preview shows the same reading order.

**Fallback.** With AI disabled, unavailable, over budget, or returning
invalid output, the endpoint returns mode `deterministic_fallback`: your
original wording with numeric bullets first, matched skills first, the exact
job title as headline, rating = score/10 with the same verdict thresholds,
and keyword groups from the matcher. The panel labels this "basic version
(AI unavailable)" and downloads still work. Edits in the panel are saved with
`PUT /api/tailored/{tailorId}` and the downloads render that stored version.

## Docs

- `docs/SYSTEM_DESIGN.md` — how it fits together and why
- `docs/deploy.md` — production deployment, backups, monitoring
- `docs/runbook.md` — deploy/rollback, DLQ replay, secret rotation, restore
- `docs/api.md` — external APIs (AI providers, job sources) and the REST API;
  generated OpenAPI specs in `docs/openapi/` (internal-only, regenerated by
  `deploy/scripts/generate-openapi.sh`)
- `docs/privacy.md` — privacy policy (same text as the in-app `/privacy` page)
- `docs/acceptance.md` — acceptance-criteria walkthrough (B6)
- `docs/adr/` — architecture decision records
- `docs/sections/` + `docs/tasks/` — the spec, split by section, and the task list
