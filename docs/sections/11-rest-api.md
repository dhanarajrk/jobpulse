## 11. REST API Contract (via gateway, prefix `/api`)

All endpoints require a valid access token (httpOnly cookie `access_token`, or an `Authorization: Bearer` header for tests and tools) except the public ones marked below. A missing or invalid token returns 401. A resource owned by someone else returns 404 (never 403, so existence is not leaked). Every POST, PUT, PATCH and DELETE must carry the header `X-Requested-By: job-finder`.

| Method | Path | Description |
|---|---|---|
| GET | `/auth/login/google` | public: starts the Google login (authorization code with PKCE) |
| GET | `/auth/callback/google` | public: Google redirects here; creates or updates the user, sets cookies, redirects to the app |
| POST | `/auth/refresh` | rotates the refresh token and sets a new access token cookie |
| POST | `/auth/logout` | revokes the refresh token family and clears cookies |
| GET | `/me` | current user `{id, email, name}` |
| DELETE | `/me` | deletes the account and all data (publishes `user.deleted`) |
| POST | `/resumes` | multipart `file` (PDF/DOCX, max 5 MB). Returns `{profileId, profile}` |
| GET | `/profiles` | the user's profiles (max 5) |
| GET | `/profiles/{id}` | fetch profile |
| PUT | `/profiles/{id}` | user-edited profile (validated against section 7) |
| DELETE | `/profiles/{id}` | delete a profile |
| POST | `/searches` | `{profileId, maxAgeDays (1, 3, 7 or 14; default 7), country (default from profile, IN), state?, locations[], scope (city, state or country; default country), remoteOk, includeGlobalRemote (default false), includeSeniorRoles (default false), refresh (default false)}`. Returns `{searchId}` |
| GET | `/searches/{id}/stream` | SSE stream |
| GET | `/searches/{id}/results` | all results so far |
| GET | `/searches/{id}/deeplinks` | portal deep links |
| POST | `/searches/{id}/jobs/{jobId}/tailor` | Phase 2: runs the tailor agent for ONE job, only on a user click. Cached 1 hour; `?regenerate=true` forces a new run. Returns the section 14.6 response |
| PUT | `/tailored/{tailorId}` | Phase 2: save the user's edits to the tailored resume |
| GET | `/tailored/{tailorId}/resume.pdf` and `/tailored/{tailorId}/resume.docx` | Phase 2: download the one-page resume (rendered by code, no AI) |
| POST | `/saved-searches` | save a search `{name, profileId, search form values, digestEnabled}`; max 5 per user |
| GET | `/saved-searches` | list the user's saved searches |
| PATCH | `/saved-searches/{id}` | rename, pause or resume the digest |
| DELETE | `/saved-searches/{id}` | delete |
| GET | `/unsubscribe?token=` | public: shows a confirmation page for a signed unsubscribe token |
| POST | `/unsubscribe` | public: disables the digest (also the RFC 8058 one-click target) |
| GET | `/health` | public: gateway liveness only |

SSE events: `source_started {source}`, `jobs {source, jobs: ScoredJob[]}`, `source_error {source, message}`, `done {totalJobs, durationMs}`. `ScoredJob` = normalized job plus `{score, matchedSkills, missingSkills, reasons}`.

`POST /searches` always reads the profile saved on the server, which is the user's edited version. The search form's values (freshness, country, state, scope, remote options) apply to that one search and override the profile's location fields.

Errors use RFC 7807 `application/problem+json` without stack traces or internal details. Reject non-PDF/DOCX by magic bytes. API documentation is generated with springdoc-openapi and served only on the internal network.
