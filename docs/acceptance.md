# Acceptance walkthrough (B6 + C3) — criteria 1–8, 12–15 and 17–23

Date: 11 Dec 2026 (B6); Phase 2 addendum 12 Dec 2026 (C3). Scope per
`docs/tasks/B6.md`: criteria 1–7 and 17–23 from
`docs/sections/18-acceptance-criteria.md`. The C3 addendum below covers the
Phase 2 criteria 8 and 12–15; 9–11 and 16 were covered by earlier stages and
are not re-audited here.

Verdicts: **PASS** = automated evidence exists and is green. **PARTIAL** =
mechanism exists and is locally tested, but one leg can only be proven
outside this repo/CI run (live Google, real SMTP, or the first GitHub run).

| # | Verdict | Evidence |
|---|---|---|
| 1 | PASS | No-AI-key path is the default fallback: `RuleBasedProfileParserTest`, `ResumeServiceTest` (resume-service). The parser is local regex/heuristic code — no wall-clock <5 s assertion exists, but it completes in milliseconds in tests and makes no network call. |
| 2 | PASS | Provider chain fall-through: `AiProviderChainTest`. PII: `PiiStripperTest.removesEmailPhoneAndProfileLinks`, `.removesStreetAddressButKeepsCityStateAndCountry` (city/state/country kept), `.removesIndianPhoneVariants`. Any LLM failure falls back silently: `ProfileParserTest`. |
| 3 | PASS | `SearchStreamingTest.collectingSearchStillReturnsGoodJobsWhenOneSourceFails` and `.emitsStartedThenBatchOrErrorPerSource` (per-source error event, stream continues); sources mocked with WireMock in `GreenhouseSourceTest`/`LeverSourceTest`/`AdzunaSourceTest`. SSE through the gateway: `GatewayIntegrationTest` (stream route). No wall-clock <5 s assertion; first-result latency depends on live source APIs. |
| 4 | PARTIAL | Enforced in code: `Freshness.keep(job, now, request.maxAgeDays())` in `JobSearchService` before scoring, unknown-date jobs flagged. No dedicated boundary unit test for the freshness window — flagged as a test gap. |
| 5 | PASS | `ScoringServiceTest.sameInputAlwaysGivesSameScore`, `.perfectMatchScoresNear100`; every `ScoredJobDto` carries `score`, `matchedSkills`, `missingSkills` (see `docs/openapi/matching-service.json`). Scoring is deterministic Java code (ADR 0004). |
| 6 | PASS | `deploy/scripts/scan-compose.py` renders and checks the prod compose file; dev override boots locally (infra + all five services booted for OpenAPI generation on 11 Dec 2026, Flyway migrations applied). Clean-clone run needs `.env` + JWT keypair + built `web/dist` — all documented in `README.md` / `docs/deploy.md`. |
| 7 | PASS | Only legal sources are fetched (Greenhouse/Lever/Adzuna APIs + aggregator). Grep of `src/main` for linkedin/naukri/indeed/foundit/glassdoor finds only generated **deep links** (`DeepLinks.java` builds search URLs for the user's browser) and the "LinkedIn" contact label in `ContactExtractor` — no server fetch. |
| 17 | PARTIAL | Mechanics proven: unauthenticated → 401 (`SecurityApiTest`, `GatewayIntegrationTest`), PKCE login redirect + Google success handler (`SecurityApiTest`, `GoogleLoginSuccessHandlerTest`), refresh-token rotation/reuse-revoke and logout (`TokenServiceTest`, `SecurityApiTest`), dev-only fake login (`DevLoginTest`; absent in prod per `SecurityApiTest`). A real Google sign-in against a deployed domain cannot run in CI — manual check via README flow. |
| 18 | PASS | Ownership matrix: `ProfileSecurityTest` (other user 404 on GET/PUT profile), `SearchSecurityTest.otherUsersSearchIs404OnResultsStreamAndDeeplinks` + `SearchServiceTest.anotherOwnerGetsNotFound` (incl. stream), `SavedSearchSecurityTest.otherUsersSavedSearchIs404OnPatchAndDelete` (404, row unchanged, delete never called). Tailored downloads: `TailorDownloadTest` (other-owner 404 on PDF/DOCX) — see C3 addendum #13. |
| 19 | PASS | Transactional outbox: `OutboxRelayTest` (auth-service). Consumers purge per service: `RabbitUserDeletedTest` in resume-service and job-aggregator-service (Testcontainers), notification purge consumer likewise. Failure-then-retry completion is covered by the redelivery tests in `RabbitDigestTest` pattern. The 1-minute bound comes from the relay poll interval, not a timed assertion. |
| 20 | PARTIAL | Pipeline proven with Testcontainers (Postgres + RabbitMQ) and a mock `JavaMailSender`: `RabbitDigestTest` (digest.requested → email.send), `DigestServiceTest` (once-per-day + only-unsent jobs + paused flag), `UnsubscribeTokenServiceTest` (one-click unsubscribe). Actual delivery to **MailHog** is a manual dev-compose check (SMTP host `mailhog`), not asserted in CI. |
| 21 | PASS | `RabbitDigestTest`: redelivery without duplicate send (idempotent consumer), poison message → DLQ. `RabbitDownContextTest` (job-aggregator boots and serves with RabbitMQ stopped). Gateway also fails open to in-memory rate limiting without Redis (`GatewayIntegrationTest`). |
| 22 | PARTIAL | Locally proven: `scan-compose.py` (only Caddy publishes 80/443, non-root/read-only/`cap_drop: ALL`, limits/restart/logging, pinned images), health/readiness groups wired to compose healthchecks (`ActuatorExposureTest`), backup restore **PASS recorded 11 Dec 2026 in `docs/runbook.md`** (B4), runbook exists. First push run 48826527492 (11 Dec 2026): backend, frontend and both CodeQL legs PASS; deploy build-push PASS (multi-arch GHCR images published, deploy job waiting at `production` approval). Failures: all 6 Trivy legs died on unresolvable action tag (`@0.28.0` lacked the `v` prefix → fixed to `@v0.28.0`); gitleaks flagged 5 benign findings (SHA256 hashes of the public dev-default RabbitMQ passwords in `deploy/rabbitmq/definitions.json`, plus a deliberate fake marker in `ResumeControllerTest`) → `.gitleaksignore`. Local Trivy scans of the current images then showed fixable Java CVEs (jackson, netty, amqp-client, bcprov, spring-cloud-gateway) and alpine OS CVEs. Fixes applied: Spring Cloud 2025.0.0→2025.0.3; root-pom pins (jackson-bom 2.21.7, netty-bom 4.1.137, amqp-client 5.34.0, bcprov-jdk18on 1.87, tomcat 10.1.63, postgresql 42.7.12); `RUN apk upgrade --no-cache` in all 6 Dockerfiles; `.trivyignore` entries for CVE-2026-47890/47892/47884 (Framework 6.2 line has no OSS fix — enterprise-only; not exploitable here as the app renders no views, revisit at Boot 4). Local verification: `mvn -B verify` green, all 6 images rescan 0 HIGH/CRITICAL (with the documented ignores), gitleaks local rescan 0 leaks. Rerun on GitHub @9a2fb92 (run 48896724027, 11 Dec 2026): **CI fully green** — backend, frontend, both CodeQL, gitleaks and all 6 Trivy legs PASS (Trivy now runs via the pinned `ghcr.io/aquasecurity/trivy:0.58.2` docker image because `trivy-action@v0.28.0`'s internal `setup-trivy@v0.2.1` reference no longer resolves; fix `9a2fb92`). Deploy build-push PASS; the VM deploy job remains pending by design (no VM/secrets yet — interview demo runs locally via Cloudflare Tunnel, see `docs/runbook.md`). Criterion stays PARTIAL only for the actual VM deploy. Grafana/Prometheus provisioning is from B5. |
| 23 | PARTIAL | Headers: `deploy/scripts/check-headers.sh` recorded PASS in B4 runbook and re-run by smoke tests (`SMOKE_HEADERS=1`). Cookies HttpOnly (+Secure/SameSite attributes): `DevLoginTest`, auth cookie tests in `SecurityApiTest`. Missing `X-Requested-By` on state-changing calls rejected: per-service security tests (`ProfileSecurityTest`, `SearchSecurityTest`, `SavedSearchSecurityTest`, `SecurityApiTest`). CORS: app origin only, foreign origin 403 (`SecurityApiTest`). No secrets in repo: `.gitignore` covers `.env`/keys and gitleaks runs in CI. First CI run (11 Dec 2026) failed gitleaks on the 5 benign findings listed in #22; `.gitleaksignore` added, local rescan clean (0 leaks, 19 commits) — green rerun on GitHub @9a2fb92 (run 48896724027) PASS. |

## Phase 2 addendum (C3, 12 Dec 2026)

Backend targeted run (matcher + aggregator tailor tests): **BUILD SUCCESS**,
matching-service 9 tests green. Frontend: `npm test` 24/24 in 6 files;
`npm run build` with `VITE_FEATURE_TAILOR=true` green. No live AI provider
was called, so the "agent" legs below are proven with mocked/stubbed
providers; the 30 s bound is enforced by the agent's limit/timeout config in
code, not a wall-clock assertion.

| # | Verdict | Evidence |
|---|---|---|
| 8 | PASS (mocked AI) | Click-only: `ResultsPage.test.jsx` (no tailor request before the click; a second click shows the cached result with still one call) and `TailorPanel.test.jsx` (cached open makes no call; missing contact blocks the call until saved). Server: `TailorServiceTest.firstCallHitsMatchingSecondHitsCacheRegenerateForces`. Verdict thresholds/clamped rating and deterministic fallback: `TailorAgentServiceTest` (5 tests). No invented skills: post-processing drops skills absent from profile/evidence (`TailorPostProcessor`, covered by `TailorAgentServiceTest`); fallback mode renders in the panel banner test. |
| 12 | PASS | Same cache test as #8 (`TailorServiceTest`): second call hits Redis cache, `regenerate=true` forces a new matching call. Frontend cache leg: `ResultsPage.test.jsx` second-click test. |
| 13 | PASS | `TailorDownloadTest` (one-page PDF/DOCX via `ResumeRenderer`, filename `{First}_{Last}_Resume.pdf`, other-owner 404) and `ResumeRendererTest` (single-column order, no tables/images). Frontend preview "How an ATS reads it" asserted in `TailorPanel.test.jsx`. |
| 14 | PASS | `KeywordMatcherTest` (golden covered/addable/notInProfile split) and post-processor headline = exact posting title; real titles/companies/dates overwritten from the profile. Panel renders the three keyword groups, ATS %, rating/10 and verdict badge in both `agent` and `deterministic_fallback` modes (`TailorPanel.test.jsx`). |
| 15 | PASS | `TailorAgentServiceTest`: outbound payload carries no email/phone markers; `TailorProfileDto` has no contact field. Contact details are added only at render time (`ResumeRenderer`). |

## Known gaps (honest list)

1. No dedicated freshness-window boundary test (#4).
2. First GitHub Actions run (CI + deploy + Trivy/CodeQL/gitleaks verdicts) not yet executed (#22, #23).
3. Digest delivery to a real SMTP server (MailHog) is manual-only; CI uses a mock mailer (#20).
4. Real Google login is manual-only (#17).
5. No wall-clock timing assertions for the <5 s budgets (#1, #3) — local components are fast by construction; live source latency is outside test control.
