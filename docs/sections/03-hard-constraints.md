## 3. Hard Constraints

| # | Constraint |
|---|---|
| C1 | **No scraping** of LinkedIn, Naukri, Indeed, Foundit, Glassdoor or any site whose terms forbid it. Only official APIs, public ATS JSON endpoints, and generated deep links. |
| C2 | Everything must be **free**: open-source tools and free tiers only. AI parsing is tried **first** through a provider chain (Groq, then Cloudflare Workers AI, then OpenRouter, then Gemini), skipping any provider without a key or that is unavailable; if every provider fails or none is configured, the rule-based parser is used. The app must still work end to end with **no AI key at all**. |
| C3 | Job results must be **fresh**: default posted within the last 7 days; user can choose 1, 3, 7 or 14 days. |
| C4 | Never send PII (email, phone, street address, personal profile links) to any LLM. Strip first. |
| C5 | Uploaded files are deleted right after text extraction. Only the profile JSON is stored. |
| C6 | All secrets come from environment variables. No keys in code or git. |
| C7 | Every external call has a timeout, retry and circuit breaker (Resilience4j). |
| C8 | Ranking is deterministic code. The LLM never decides the ranking. |
| C9 | **Location scope:** only jobs located in the user's country (default India) are returned, plus remote jobs that explicitly name that country. The user's state and cities rank higher. Worldwide-remote jobs are excluded unless the user turns them on. |
| C10 | **Relevance:** results must mostly match the candidate's skills and experience level. A matching title is not required (generic titles such as "Software Engineer 1" are allowed), but skills must match (sections 9.9 and 10). Roles that need clearly more experience than the candidate has are hidden by default. |
| C11 | **Authentication:** every feature except the landing and privacy pages requires Google sign-in. Every resource has an owner and every request is checked against it; another user's data is never readable, changeable or even confirmable (404). |
| C12 | **Production readiness (section 22):** HTTPS only, security headers, least-privilege database users, non-root containers, backups, health checks, metrics, CI/CD with security scanning, and a runbook. Free tools only. |
| C13 | **Messaging:** RabbitMQ carries events and background work only. Anything a user waits for uses REST. Messages are durable, consumers are idempotent, and failures go to a dead-letter queue. |
| C14 | **User data:** a user can delete their account and all their data at any time, and the deletion reaches every service. Resume files are still deleted right after text extraction. |
