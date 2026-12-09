## 6. Core User Flow

1. The user signs in with Google (section 20). The user record is created on first login.
2. `POST /api/resumes` with a file. Text is extracted and the file deleted.
3. If AI is enabled and available, the LLM builds the profile from PII-stripped text. If AI is disabled, unavailable or returns invalid output, the rule-based parser builds it instead.
4. UI shows the profile in an **editable form**, including country, state and cities. The edited profile is the source of truth, and edits are saved to the server (`PUT /api/profiles/{id}`).
5. User clicks "Find jobs": the UI first saves any unsaved profile edits, then `POST /api/searches` (which uses the saved, edited profile, not the original parse) returns `searchId`.
6. UI opens `GET /api/searches/{searchId}/stream` (SSE).
7. Aggregator fans out to sources in parallel, normalizes, filters by freshness, location (country scope) and relevance, dedupes, asks matching-service to score, and streams batches.
8. UI renders a ranked list that re-sorts as batches arrive.
9. (Optional) The user clicks "Save this search". Each day the notification-service emails a digest of new matching jobs (section 21).
10. (Phase 2) User clicks "Tailor resume for this job" on one job to run the tailor agent (never automatic), then downloads the one-page resume.
11. The user can sign out, or delete the account and all data at any time.
