# Where to put these files

Extract this pack into the ROOT of your project repo (the folder that will hold `app/`, `web/`, `deploy/`). Keep the folder layout as is.

```
your-repo/
  AGENTS.md                      <- must stay at the repo root
  docs/
    JOB_FINDER_SPEC.md           <- full spec v3 (source of truth)
    SYSTEM_DESIGN.md             <- reasons for decisions (read only if needed)
    sections/                    <- the spec split by section (01 to 23)
    tasks/                       <- A1-A11, B1-B6, C1-C3, one per work session
```

You can delete this file after copying. If you already extracted v1, delete the old `docs/` and `AGENTS.md` first.

## What changed from v1
- AI key optional: the app works without one, using a rule-based parser (see v2.1 below for the AI-first order).
- Dropped in v2 (some were re-added in v3: RabbitMQ, notification service, digests, saved searches, Prometheus/Grafana, Groq/OpenRouter in v2.2, Tailwind in v2.4): Zipkin, TypeScript, tracker, extra job APIs.
- Frontend is JavaScript (Tailwind CSS since v2.4).
- Services: gateway plus 3 (resume, job-aggregator, matching).
- Phase 2 is now a bounded job-advisor agent (tool calling, max 5 steps, rating clamped to the deterministic score, server-computed verdict, honest tailoring, deterministic fallback).

## v2.1 changes
- AI parsing is now tried FIRST (when a key exists); the rule-based parser is the fallback.
- Results are country-scoped (default India), with the user's state and cities ranked higher.
- Relevance is by skills and experience, not title: generic titles like "Software Engineer 1" are allowed.
- Scoring weights: skills 50, experience 20, title 10, location 10, freshness 10. Refresh button bypasses the cache.

## v2.2 changes
- AI provider chain: Groq, then Cloudflare Workers AI, then OpenRouter, then Gemini, then the rule-based parser. Order is set in `AI_PROVIDERS`.
- Two classes cover all four providers (OpenAI-compatible and Gemini). Total AI time budget is 15 s.
- The Phase 2 agent uses only providers whose free model supports tool calling.

## v2.3 changes
- Tailoring runs only when you click "Tailor resume for this job" on one job. It is cached for an hour and rate-limited.
- Tailored resume follows "Format 4": chronological, one page, single column, sans-serif, keyword-dense. Rendered by code (PDF and DOCX) as `FirstName_LastName_Resume.pdf`.
- Internal keyword match (goal 80%), honest tailoring (no invented skills, titles or numbers), exact job title in the headline.
- The profile now stores original bullets, dates and contact details. Contact details are never sent to AI.
- Phase 2 tasks are now C1 (agent), C2 (renderer), C3 (UI).

## v2.4 changes
- Frontend uses Tailwind CSS instead of plain CSS.
- Search always uses your edited profile (edits are saved before "Find jobs" runs).

## v3 changes (production-ready)
- Google login (server-side OIDC with PKCE), our own JWT plus rotating refresh token in httpOnly cookies, per-user data and ownership checks, account deletion.
- Saved searches with a daily email digest. In Stage A it runs in-process (A11); in Stage B it runs through RabbitMQ (B3).
- RabbitMQ carries `user.deleted` (transactional outbox) and the digest queues, with dead-letter queues and idempotent consumers. REST stays for anything a user waits for.
- Services: gateway plus 5 (auth, resume, job-aggregator, matching, notification).
- Production readiness: Caddy HTTPS, security headers, hardened containers, per-service databases, backups with a tested restore, Prometheus and Grafana, CI/CD with CodeQL, gitleaks and Trivy, runbook.
- Sign-in is now required. Profiles no longer expire after 24 hours; the user can delete everything.
- Practical needs: a VM with at least 6 GB RAM (Oracle Always Free ARM is the usual free choice, VERIFY), a domain or free subdomain for HTTPS, a Google OAuth client (the spec says VERIFY the consent screen limits), and a free SMTP account.
- Task order: A1 to A11, then B1 to B6, then C1 to C3.

## How to use with OpenCode (or any coding agent)
1. Open the repo root in OpenCode so it picks up `AGENTS.md`. (Check OpenCode's docs to confirm it reads `AGENTS.md`; if not, point it at the file in your first prompt.)
2. Start a fresh session for every task.
3. Prompt only: `Do docs/tasks/A1.md`
4. Review the diff, run the tests, commit, then start a new session for the next task.
5. Do not begin Stage B (B1 to B6) until A1 to A11 are done, and do not begin Phase 2 (C1 to C3) until B6 is done.

## Saving tokens
- Do not ask the agent to "read the whole spec". Each task lists exactly what to read.
- Paste only the failing part of an error, not the full log.
- Use your strongest available model for A3 (parser), A8 (scoring), A10 (auth), B3 (messaging) and C1 (agent).
