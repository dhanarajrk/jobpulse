# External APIs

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
- The whole chain has a 15-second budget. Each provider call has a 10-second timeout and two
  retries, all enforced through Resilience4j.
- `ai.endpoints.*.supports-tools` is `false` by default. The resume parser does not use tools.
- Contact data is stripped before any request and restored from the local extractor afterwards.
  Responses are checked against `locations.json` and `skill-aliases.json`; unknown locations
  fall back to the rule-based parser.
- Gemini's free-tier data terms are the weakest of the four. Keep `GEMINI_API_KEY` unset for
  sensitive deployments, or use the paid tier.

## Job sources

Not yet added (later tasks). Every source must be an official API, a public ATS endpoint or a
generated deep link. LinkedIn, Naukri, Indeed, Foundit and Glassdoor are never scraped.
