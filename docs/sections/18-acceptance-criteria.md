## 18. Acceptance Criteria

1. With **no AI key** (or AI failing), the rule-based fallback yields an editable profile in under 5 s.
2. With at least one AI key, the LLM is tried first through the provider chain (a failing provider falls through to the next). The outbound request contains no email, phone or street address but keeps city, state and country (verified by a test), and any LLM failure silently falls back to the rule-based profile.
3. A search returns first results within 5 s and streams more; killing one source mid-search does not break the stream.
4. No returned job is older than the selected window (unless flagged "date unknown").
5. Each job has a score, matched and missing skills; the same input always gives the same score.
6. `docker compose up` starts the whole system from a clean clone with only a `.env` file added.
7. No code path fetches LinkedIn, Naukri, Indeed, Foundit or Glassdoor pages.
8. Phase 2: the tailor agent runs ONLY when the user clicks "Tailor resume for this job" (never automatically, never in the background, never in bulk). It returns within 30 s; the verdict always matches the rating thresholds; tailored text never adds a skill absent from the profile; with AI disabled the endpoint returns the deterministic fallback.
9. Every returned job is located in the search country (or is remote and names it). Jobs from other countries never appear unless `includeGlobalRemote` is on, and a job in the user's state ranks above an otherwise equal job elsewhere in the country.
10. A job with a generic title (for example "Software Engineer 1") and a strong skill match appears in results. A fresher profile never sees jobs requiring 2 or more years unless `includeSeniorRoles` is on.
11. Disabling the first provider (invalid key) makes the chain use the next provider without code changes; with every provider disabled the rule-based parser is used.
12. Phase 2: clicking Tailor twice for the same job and profile returns the cached result with no AI call; only an explicit Regenerate makes a new call.
13. Phase 2: the generated PDF is one page, single column, Helvetica, with no tables, text boxes, images or photo, named `FirstName_LastName_Resume.pdf`, and text extracted from it reads in order: header, summary, skills, experience, projects, education (the "Notepad test").
14. Phase 2: the headline contains the posting's exact job title; experience entries keep the candidate's real titles, companies and dates; the keyword match percentage is shown with the missing keywords split into "addable" and "not in your profile".
15. No contact detail (email, phone, links) appears in any request to an AI provider (verified by a test).
16. Search uses the edited profile: after editing skills, titles or locations in the review screen and clicking "Find jobs", the generated queries and results reflect the edits, not the original parse. Editing the profile also invalidates any cached tailor result.
17. Login: unauthenticated requests to any protected endpoint return 401. After Google sign-in the user reaches the app. Logout revokes the refresh token. An expired access token is silently refreshed once.
18. Isolation: user A cannot read, change, delete, stream or download user B's profile, search, results, saved search or tailored resume (always 404). An automated test covers every endpoint that takes an `{id}`.
19. Account deletion: deleting the account removes the user's data in every service through the `user.deleted` event within 1 minute, and the deletion still completes after a consumer failure and retry (integration test).
20. Digests: a saved search with the digest enabled produces at most one email per day containing only jobs not sent before. One-click unsubscribe works. Pausing stops emails.
21. Messaging reliability: killing a consumer mid-message causes redelivery without a duplicate email. A poison message lands in the dead-letter queue. Searches, uploads and tailoring still work with RabbitMQ stopped.
22. Production: `docker compose up` from a clean clone plus `.env` runs behind HTTPS with Caddy; only ports 80 and 443 are published; all containers run as non-root; health and readiness checks work; metrics appear in Grafana; CI runs tests, CodeQL, secret and dependency scans and a container scan, builds multi-arch images and deploys by tag with a smoke test; a backup restore has been tested and documented; the runbook exists.
23. Security: the headers in section 22.1 are present; cookies are HttpOnly, Secure and SameSite; state-changing requests without `X-Requested-By` are rejected; CORS allows only the app origin; no secrets are in the repository (secret scan in CI).
