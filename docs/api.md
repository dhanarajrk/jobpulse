# APIs

This document has two parts: the **external APIs** the app calls (LLM
providers, job sources, Google OAuth — verified against official docs), and
the app's own **REST API** (further below).

## External APIs

Checked against the official documentation on 2026-12-10. The application only sends
PII-stripped resume text; contact details are extracted locally and never sent.

## LLM providers (optional resume parsing)

| Provider | Endpoint | Auth | JSON output | Free tier | Tools | Data terms |
|---|---|---|---|---|---|---|
| Groq | `POST https://api.groq.com/openai/v1/chat/completions` | `Authorization: Bearer GROQ_API_KEY` | OpenAI-compatible `response_format: {"type":"json_object"}` (also `json_schema`) | 30 RPM / 1,000 RPD / 8,000 TPM / 200,000 TPD per free model | Yes | No training on inputs/outputs without permission; no default inference retention; abuse logs up to 30 days; ZDR self-serve |
| Cloudflare Workers AI | `POST https://api.cloudflare.com/client/v4/accounts/{CLOUDFLARE_ACCOUNT_ID}/ai/v1/chat/completions` | `Authorization: Bearer CLOUDFLARE_API_TOKEN` | OpenAI-compatible `response_format` | 10,000 Neurons/day | Model-dependent | No training on Customer Content; standard inference not retained after the response |
| OpenRouter | `POST https://openrouter.ai/api/v1/chat/completions` | `Authorization: Bearer OPENROUTER_API_KEY` | OpenAI-compatible `response_format: {"type":"json_object"}` (also `json_schema`) | 20 RPM / 50 RPD while credits < $10; 1,000 RPD after | Model-dependent | OpenRouter does not train on prompts and does not store them unless opted in; upstream provider retention varies; `data_collection` defaults to allow |
| Google AI Studio (Gemini) | `POST https://generativelanguage.googleapis.com/v1beta/models/{GEMINI_MODEL}:generateContent` | `x-goog-api-key: GEMINI_API_KEY` | `generationConfig.responseMimeType: "application/json"`, optional `responseSchema` (OpenAPI subset) or `responseJsonSchema` | Project-specific, e.g. Flash ~5 RPM / 20 RPD, Flash-Lite ~15 RPM / 500 RPD | Yes | **Free tier content may be used to improve Google products and read by human reviewers outside the EEA, Switzerland and the UK.** Paid tier is not used for improvement. |

### Implementation notes

- Groq, Cloudflare Workers AI and OpenRouter expose the same chat-completions request and
  response shape, so they share `OpenAiCompatibleProvider`. Only Gemini needs its own class.
- Base URLs, API keys and model IDs come from environment variables only
  (`GROQ_*`, `CLOUDFLARE_*`, `OPENROUTER_*`, `GEMINI_*`). No model name is hard-coded.
- `AI_PROVIDERS` sets the chain order; the default is `groq,cloudflare,openrouter,gemini`.
- A provider without a key or model is skipped before any HTTP call. With `AI_ENABLED=false`
  the chain is empty and parsing is entirely rule-based.
- HTTP 429, a timeout, or an open circuit starts a five-minute cooldown for that provider.
  Invalid JSON gets one retry on the same provider, then the chain moves on.
- Resume parsing has a 55-second chain budget and 45-second per-provider timeout, enforced
  through Resilience4j. OpenRouter retries HTTP 429/503 twice with exponential backoff.
- `ai.endpoints.*.supports-tools` is `false` by default. The resume parser does not use tools.
- **OpenRouter fallback array (verified against OpenRouter's model-fallbacks docs):** when
  `ai.endpoints.openrouter.models` is set, requests send `model` = first entry plus the full
  `models` array, so OpenRouter fails over server-side on rate-limit/downtime within one request.
  `Authorization: Bearer …`, `HTTP-Referer` (`site-url`, env `OPENROUTER_SITE_URL`) and `X-Title`
  (`app-name`, env `OPENROUTER_APP_NAME`) headers are sent. Whole-request HTTP 429/503 retries
  with exponential backoff (500 ms doubling, 3 attempts), then the chain cooldown applies.
  Resume parsing and tailoring use `gemma-4-31b-it:free > openrouter/free`
  (the defaults are free; a paid `OPENROUTER_MODEL` override can incur charges). When set,
  `OPENROUTER_MODEL` is prepended to the array. Tailoring runs OpenRouter single-shot JSON via `OpenRouterTailorModel` (Spring AI's
  `OpenAiChatModel` cannot send the `models` array, and free-model tool support is unverified),
  so `OPENROUTER_SUPPORTS_TOOLS` does not gate it. No streaming or vision path exists in the
  app (tailor endpoint is synchronous JSON; resumes are text-extracted), so none was added.

### Tailor agent (Phase 2, task C1) — Spring AI verification, 2026-12-12

- **Version:** Spring AI **1.1.8** is used in matching-service only. The current Spring AI 2.1.x line
  requires Spring Boot 4.x, while this project is on Spring Boot 3.5.16, so 1.1.8 (the last line
  supporting Boot 3.4/3.5) is the compatible choice; verified against the 1.1.8 docs and the
  `spring-ai-bom`/`spring-ai-openai`/`spring-ai-client-chat` 1.1.8 artifacts.
- **Tool-calling API (1.1.x):** `@Tool`/`@ToolParam` methods on a plain class, executed by the client
  internally via `ChatClient.create(chatModel).prompt().system(...).user(...).tools(myTools).call().content()`
  (the `ToolCallingAdvisor` API is 2.x and does not apply here). Exactly the five read-only tools of
  spec 14.5 are exposed; they read only the request data.
- **Pointing one client at every provider:** `OpenAiChatModel` is built programmatically per provider
  (`OpenAiApi.builder().baseUrl(...).apiKey(...).completionsPath("/chat/completions")` + model from env):
  Groq `https://api.groq.com/openai/v1`, Cloudflare `https://api.cloudflare.com/client/v4/accounts/{id}/ai/v1`,
  OpenRouter `https://openrouter.ai/api/v1`. Gemini also has a native Spring AI module
  (`spring-ai-google-genai`), but its **OpenAI-compatible endpoint**
  `https://generativelanguage.googleapis.com/v1beta/openai` supports function calling, so the same
  `OpenAiChatModel` class is used for all four and no second client stack is added.
- **Free models / tool support:** tool support stays **model-dependent** (see the table above: Groq and
  Gemini advertise tools; Cloudflare and OpenRouter depend on the chosen model). Nothing is hard-coded:
  a provider tailors only when `AI_ENABLED=true`, key and model are set, **and** the operator sets
  `<PROVIDER>_SUPPORTS_TOOLS=true` for a model verified to support tools. Otherwise matching-service
  returns the deterministic fallback and makes no AI call. Gemini free-tier data terms above apply
  unchanged to tailoring.
- Contact data is stripped before any request and restored from the local extractor afterwards.
  Responses are checked against `locations.json` and `skill-aliases.json`; unknown locations
  fall back to the rule-based parser.
- Gemini's free-tier data terms are the weakest of the four. Keep `GEMINI_API_KEY` unset for
  sensitive deployments, or use the paid tier.

## Job sources

Every source is a public ATS endpoint. LinkedIn, Naukri, Indeed, Foundit and Glassdoor are never
scraped. Board slugs live in `app/src/main/resources/companies.yml` (author extends it).

| Source | Endpoint | Response |
|---|---|---|
| Greenhouse | `GET https://boards-api.greenhouse.io/v1/boards/{slug}/jobs?content=true` | `{"jobs":[...],"meta":{...}}` |
| Lever | `GET https://api.lever.co/v0/postings/{slug}?mode=json` | bare JSON array (`[]` is a valid empty result) |
| Adzuna | `GET https://api.adzuna.com/v1/api/jobs/{country}/search/{page}` | `{"count":n,"results":[...]}` |

Verified on 2026-12-10 against the official API docs and live endpoints:

- Greenhouse job fields used: `id` (int), `title`, `location.name`, `absolute_url`, `company_name`,
  `first_published` (ISO instant, preferred) or `updated_at` (ISO instant), `content` (HTML).
  `content` is HTML-escaped twice in live responses (for example `&amp;lt;p&amp;gt;`), so
  `HtmlToText` unescapes entities twice before stripping tags. Confirmed slugs: `airbnb`.
- Lever posting fields used: `id` (uuid string), `text` (title), `categories.location`,
  `categories.commitment`, `workplaceType`, `hostedUrl`, `applyUrl`, `createdAt` (epoch millis),
  `descriptionPlain` (or `description` as HTML). There is no company field on a posting.
  Confirmed slug: `spotify` (empty array at the time of checking).
- Dates differ by source: Greenhouse is ISO text, Lever `createdAt` is epoch milliseconds.
  A missing/unparseable date keeps the job with a "date unknown" badge and ranks it below dated jobs.

### Adzuna (keyed free API)

Verified on 2026-12-10 against the official OpenAPI spec at
`https://developer.adzuna.com/swagger/spec/test2.json` and the endpoint reference at
`https://developer.adzuna.com/docs/search`.

- The country is a **lowercase path segment**, not a query parameter. The spec enumerates
  `gb, us, at, au, be, br, ca, ch, de, es, fr, in, it, mx, nl, nz, pl, sg, za`. India (`in`)
  is supported. The page number is also a path segment (`/search/1`). An unsupported country
  disables the source (`supports` returns false); missing `ADZUNA_APP_ID` / `ADZUNA_APP_KEY`
  disables it too, with no HTTP call.
- Query parameters used: `app_id`, `app_key`, `results_per_page=50`, `what` (only the best generated
  query — primary title + top skill), `max_days_old` (the search freshness window) and
  `sort_by=date`. An `Accept: application/json` header is sent to avoid the JSONP default.
  `where` is scope-aware: Adzuna treats it as a geocentre plus a radius (`distance`, default 5 km,
  which would return almost nothing for a state), so CITY sends the first location + `distance=50`,
  STATE sends the state (else first location) + `distance=400`, and COUNTRY sends neither.
- Response fields used: `id`, `title`, `company.display_name`, `location.display_name`,
  `description`, `redirect_url`, `created` (ISO-8601 instant), `contract_time`
  (`full_time` → `full-time`, `part_time` → `part-time`) with `contract_type` as fallback
  (`permanent`/`contract`/`temporary` pass through unchanged).
- Differences from the ATS sources: `description` is truncated by Adzuna to 500 characters, so
  skill detection sees a snippet rather than the full posting; `redirect_url` is an Adzuna-hosted
  redirect that must be used for the apply link under Adzuna's terms, so dedupe cannot prefer a
  company-owned ATS link for these jobs.
- Quota discipline (re-verified 2026-12-17): the account's free quota is only 25 requests, so each
  search spends exactly **one** request (results are cached per source for 24 hours in Redis), a
  429/quota failure is never retried or counted by the circuit breaker, and the unattended daily
  digest search (`InternalSearchController`) excludes `adzuna` entirely. (The published free limits
  were previously recorded here as 25 requests/minute and 250/day; the implementation follows the
  stricter account quota.) Commercial use is a 14-day trial followed by a licence, and attribution
  is required. Keys live only in `ADZUNA_APP_ID` / `ADZUNA_APP_KEY`.

### Deep links (9.3C, never fetched)

Verified on 2026-12-11 against the portals' public search pages and current parameter guides.
Templates live in `app/src/main/resources/deeplinks.yml`; `DeepLinks` only fills placeholders
(`{keywords}`, `{location}`, `{days}`, `{seconds}`, `{slug}`, `{host}`) and encodes values.

- LinkedIn: `GET https://www.linkedin.com/jobs/search/?keywords={q}&location={place}&f_TPR=r{seconds}`
  where the freshness value is `r` plus seconds (86400/day, 604800/week).
- Indeed: `GET https://{host}/jobs?q={q}&l={place}&fromage={days}`; the country is the subdomain
  (`in.indeed.com` for India, `www.indeed.com` for the US) and `fromage` is days (1, 3, 7, 14).
- Naukri: `GET https://www.naukri.com/{slug}-jobs?k={q}&l={place}&jobAge={days}`; `jobAge` is the
  freshness window in days. The slug is the keywords lower-cased with hyphens.
- Foundit: `GET https://www.foundit.in/srp/results?query={q}&locations={place}&jobFreshness={days}`;
  `jobFreshness` is days. (The older `/search/jobs?query=&location=` form is not used.)

These are plain links opened by the user in a browser. The app never requests them, so no portal
terms about automated access apply. If a portal changes its parameters, edit `deeplinks.yml` only.

## Google sign-in (OAuth2 Client + PKCE, A10)

Verified on 2026-12-11 against the Spring Security 6.5 reference documentation and Google's
OAuth 2.0 / consent-screen documentation. Setup steps live in `docs/auth.md`.

- Spring Security: with `oauth2Login()`, `authorizationEndpoint().baseUri("/api/auth/login")`
  makes `GET /api/auth/login/google` start the flow, and
  `redirectionEndpoint().baseUri("/api/auth/callback/google")` plus the registration
  `redirectUri "{baseUrl}/api/auth/callback/google"` must match the URI registered with Google.
- PKCE is **not** automatic for a confidential (client-secret) client: the registration must set
  `ClientSettings.requireProofKey(true)`, otherwise no `code_challenge` is sent. Verified by a
  test asserting `code_challenge` and `code_challenge_method=S256` on the redirect to
  `accounts.google.com`.
- Spring Security 6.5 JWT classes live in `org.springframework.security.oauth2.jwt` and
  `org.springframework.security.oauth2.jose.jws` (not `org.springframework.oauth2.*`); RS256 is
  `SignatureAlgorithm.RS256`, and `ClientSettings` is the nested
  `ClientRegistration.ClientSettings`.
- Google: redirect URIs must be HTTPS, except `localhost` which is exempt; the `redirect_uri`
  must match the registered value exactly (scheme and trailing characters included).
- Consent screen **Testing** status normally limits sign-in to listed test users (max 100) and
  expires refresh tokens after 7 days — but apps requesting only the basic scopes
  (`openid`, `email`, `profile`) are exempt from the allowlist and the 7-day expiry and normally
  need no verification review. We nevertheless recommend publishing the consent screen before a
  public launch, and using separate Google projects for test and production.

## RabbitMQ / Spring AMQP (B3)

Verified on 2026-12-11 against the Spring Boot 3.5.16 AMQP documentation and the RabbitMQ
4.4 Docker image (empirically, by booting the image with our definitions).

- Boot 3.5.16's `spring-boot-starter-amqp` brings Spring AMQP 3.2.12. Publisher confirms are
  enabled with `spring.rabbitmq.publisher-confirm-type: correlated`; the confirm future is
  `CorrelationData.getFuture()` in 3.2.12, and unroutable (mandatory) returns are exposed as
  `CorrelationData.getReturned()` — older blog snippets using `getReturnedMessage()` do not
  compile against 3.2.12. We always send with `mandatory: true` and treat a returned message
  as a failed publish.
- Listeners use manual acknowledgement (`acknowledge-mode: manual`, `prefetch: 5`). The
  container's retry advice is deliberately **not** enabled: it combines badly with manual ack.
  Instead a small in-listener helper (`ManualAck`) retries the handler 3 times with doubling
  backoff and then `basicNack(tag, false, false)`, which dead-letters via the queue's
  `x-dead-letter-exchange` arguments. Ack happens only after the handler's transaction commits.
- Image: `rabbitmq:4.4-management-alpine` (4.4.1 at check time). Definitions in
  `deploy/rabbitmq/definitions.json` are imported at boot **only** when
  `management.load_definitions = /etc/rabbitmq/definitions.json` is set in `rabbitmq.conf`
  (RabbitMQ 4.4 does not auto-discover the file) and only into an empty data directory —
  changing definitions later requires removing the `rabbitmq-data` volume.
- There is no `guest` user: `RABBITMQ_DEFAULT_USER` is the administrator `jobpulse_admin`
  (first boot only), `rabbitmq.conf` sets `loopback_users.guest = false`, and the definitions
  declare one limited-permission user per service (`jobpulse_auth`, `jobpulse_resume`,
  `jobpulse_notify`, `jobpulse_aggregator`). Verified empirically: `rabbitmqctl list_users`
  shows exactly those five users and `guest` cannot authenticate.
- Topology mirrors the code-declared beans in `common`'s `Messaging`: topic exchange
  `jobfinder.events`, direct DLX `jobfinder.dlx`, durable queues with persistent messages,
  `<queue>.dlq` queues for `user.deleted` consumers, `digest.requested` and `email.send`.

## Observability (B5, verified 2026-12-11)

- **Structured JSON logging (Boot 3.5.16):** no extra library is needed. Setting
  `logging.structured.format.console: ecs` makes Logback's
  `ElasticCommonSchemaStructuredLogFormatter` emit one JSON object per line; the ECS
  formatter copies **every** MDC pair into the JSON and fills `service.name` from
  `spring.application.name`. `common`'s `CorrelationFilter` puts `requestId` (from the
  gateway's `X-Request-Id` header, generated when absent) and `userId` (UUID only —
  email-like or `internal` principals become null, never the email) into MDC, so both
  appear on every log line. The gateway itself does not set MDC (reactive filters are
  thread-hopping); its downstream services log the same `requestId`.
- **Custom metrics** (Micrometer, exposed at `/actuator/prometheus` on every service):
  `jobs_fetched_total{source}`, `source_errors_total{source}`,
  `ai_calls_total{provider,outcome}` (success / error per provider attempt),
  `search_duration_seconds` (timer per search run), `digest_emails_sent_total`,
  `login_total{outcome}` (success / failure), `tailor_runs_total{mode}`
  (agent / deterministic_fallback, emitted by the C1 tailor agent).
- **RabbitMQ Prometheus plugin:** `rabbitmq_prometheus` is bundled; enabling it via the
  mounted `deploy/rabbitmq/enabled_plugins` file
  (`[rabbitmq_management,rabbitmq_prometheus].`) starts an HTTP listener on TCP **15692**
  with path `/metrics`. Endpoint auth is optional and left **off by design** — the port is
  reachable only inside the compose `app` network, never published. Verified empirically
  against `rabbitmq:4.4-management-alpine`: the aggregated `/metrics` exposes
  `rabbitmq_queue_consumers` (unlabeled), while per-queue depth needs the detailed scrape
  `/metrics/detailed?family=queue_coarse_metrics`, which exposes
  `rabbitmq_detailed_queue_messages{queue,vhost}` (plus `_ready` / `_unacked` gauges).
  There is **no** detailed `queue_consumers` metric — the Grafana RabbitMQ dashboard and
  the `DLQDepthAboveZero` alert (`sum(rabbitmq_detailed_queue_messages{queue=~".*\\.dlq"}) > 0`)
  are written against these real names (`promtool check rules` passes).
- **Pinned monitoring images:** `prom/prometheus:v3.5.0`, `grafana/grafana:12.2.0`,
  `prom/node-exporter:v1.8.2`, `prom/blackbox-exporter:v0.25.0` (verified to exist via
  `docker manifest inspect`). Grafana 12.x has no `-alpine` variant at these tags.
  Prometheus/Grafana publish only `127.0.0.1:9090` / `127.0.0.1:3000` (SSH tunnel access);
  `deploy/scripts/scan-compose.py` now encodes exactly that exception.

---

# REST API (JobPulse itself)

All browser-facing endpoints are under `/api/*` on the gateway (Caddy ->
api-gateway). They require the `access_token` httpOnly cookie (or a Bearer
token); unauthenticated calls get `401`. State-changing calls must send the
`X-Requested-By: job-finder` header. Unknown or other users' resources get
`404`. `/internal/*` endpoints are never routed by the gateway/Caddy and
require the internal API key.

| Area | Endpoints | Service |
|---|---|---|
| Auth | `GET /api/auth/login/google`, `GET /api/auth/callback/google`, `POST /api/auth/refresh`, `POST /api/auth/logout`, `GET/DELETE /api/me` | auth-service |
| Resumes/profiles | `POST /api/resumes` (multipart upload), `GET/PUT /api/profiles/{id}` | resume-service |
| Search | `POST /api/searches`, `GET /api/searches/{id}/stream` (SSE), `GET /api/searches/{id}/results`, `GET /api/searches/{id}/deeplinks` | job-aggregator-service |
| Tailor resume | `POST /api/searches/{id}/jobs/{jobId}/tailor` (`?regenerate=true` forces; cached 1h in Redis; gateway limit 10/user/hour — the only trigger), `PUT /api/tailored/{tailorId}` (user edits, stored verbatim), `GET /api/tailored/{tailorId}/resume.pdf` and `/resume.docx` (one-page Format 4 download; `Content-Disposition` file name `{First}_{Last}_Resume.pdf/.docx`; owner-only, 404 for others), internal `POST /internal/tailor` + `GET /internal/profiles/{id}?view=llm` (PII-free) + `?view=full` (name/country/contact, rendering only — never sent to an AI provider) | job-aggregator-service / matching-service / resume-service |
| Saved searches | `POST/GET /api/saved-searches`, `PATCH/DELETE /api/saved-searches/{id}`, `GET/POST /api/unsubscribe` (public signed token) | notification-service |
| Internal | `/internal/users/{id}`, `/internal/profiles/...`, `/internal/searches/run`, `/internal/score`, `/internal/saved-searches` | per service |

Generated OpenAPI specs (springdoc) live in `docs/openapi/`
(`auth-service.json`, `resume-service.json`, `job-aggregator-service.json`,
`matching-service.json`, `notification-service.json`). They are
internal-only by design (spec 22.1): not reachable through Caddy or the
gateway. Regenerate against a running dev stack with
`deploy/scripts/generate-openapi.sh`.
