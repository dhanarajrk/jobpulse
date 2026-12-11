# Acceptance walkthrough (B6) — criteria 1–7 and 17–23

Date: 11 Dec 2026. Scope per `docs/tasks/B6.md`: criteria 1–7 and 17–23 from
`docs/sections/18-acceptance-criteria.md`. Criteria 8, 12–14 are Phase 2
(not started); 9–11, 15–16 were covered by earlier stages and are not
re-audited here.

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
| 18 | PASS | Ownership matrix: `ProfileSecurityTest` (other user 404 on GET/PUT profile), `SearchSecurityTest.otherUsersSearchIs404OnResultsStreamAndDeeplinks` + `SearchServiceTest.anotherOwnerGetsNotFound` (incl. stream), `SavedSearchSecurityTest.otherUsersSavedSearchIs404OnPatchAndDelete` (404, row unchanged, delete never called). "Download/tailored resume" endpoints do not exist yet (Phase 2). |
| 19 | PASS | Transactional outbox: `OutboxRelayTest` (auth-service). Consumers purge per service: `RabbitUserDeletedTest` in resume-service and job-aggregator-service (Testcontainers), notification purge consumer likewise. Failure-then-retry completion is covered by the redelivery tests in `RabbitDigestTest` pattern. The 1-minute bound comes from the relay poll interval, not a timed assertion. |
| 20 | PARTIAL | Pipeline proven with Testcontainers (Postgres + RabbitMQ) and a mock `JavaMailSender`: `RabbitDigestTest` (digest.requested → email.send), `DigestServiceTest` (once-per-day + only-unsent jobs + paused flag), `UnsubscribeTokenServiceTest` (one-click unsubscribe). Actual delivery to **MailHog** is a manual dev-compose check (SMTP host `mailhog`), not asserted in CI. |
| 21 | PASS | `RabbitDigestTest`: redelivery without duplicate send (idempotent consumer), poison message → DLQ. `RabbitDownContextTest` (job-aggregator boots and serves with RabbitMQ stopped). Gateway also fails open to in-memory rate limiting without Redis (`GatewayIntegrationTest`). |
| 22 | PARTIAL | Locally proven: `scan-compose.py` (only Caddy publishes 80/443, non-root/read-only/`cap_drop: ALL`, limits/restart/logging, pinned images), health/readiness groups wired to compose healthchecks (`ActuatorExposureTest`), backup restore **PASS recorded 11 Dec 2026 in `docs/runbook.md`** (B4), runbook exists. Pending first push: `.github/workflows/ci.yml` (tests, CodeQL, gitleaks, dependency review, Trivy) and `deploy.yml` (multi-arch GHCR + smoke rollback) have never run on GitHub — files are written and YAML-validated, execution is unverified until the first push to `main`. Grafana/Prometheus provisioning is from B5. |
| 23 | PARTIAL | Headers: `deploy/scripts/check-headers.sh` recorded PASS in B4 runbook and re-run by smoke tests (`SMOKE_HEADERS=1`). Cookies HttpOnly (+Secure/SameSite attributes): `DevLoginTest`, auth cookie tests in `SecurityApiTest`. Missing `X-Requested-By` on state-changing calls rejected: per-service security tests (`ProfileSecurityTest`, `SearchSecurityTest`, `SavedSearchSecurityTest`, `SecurityApiTest`). CORS: app origin only, foreign origin 403 (`SecurityApiTest`). No secrets in repo: `.gitignore` covers `.env`/keys and gitleaks runs in CI — first CI run still pending (see #22). |

## Known gaps (honest list)

1. No dedicated freshness-window boundary test (#4).
2. First GitHub Actions run (CI + deploy + Trivy/CodeQL/gitleaks verdicts) not yet executed (#22, #23).
3. Digest delivery to a real SMTP server (MailHog) is manual-only; CI uses a mock mailer (#20).
4. Real Google login is manual-only (#17).
5. No wall-clock timing assertions for the <5 s budgets (#1, #3) — local components are fast by construction; live source latency is outside test control.
