# Privacy policy

Last updated: December 2026. The same text is shown in the app at `/privacy`
(`web/src/pages/PrivacyPage.jsx`); keep the two in sync.

## What we store

- Your Google account subject ID, email address and name (from sign-in with Google).
- Parsed resume profiles you save while using the service. Your uploaded resume file is
  deleted right after its text is extracted; we never keep the file.
- Saved job searches and the jobs matched to them.
- Sign-in tokens, kept only as a SHA-256 hash so an active session can be refreshed or revoked.

## How long we keep it

Resume profiles and saved searches stay until you delete them or delete your account.
Refresh tokens expire after 14 days. When you delete your account, your user record, tokens,
profiles and saved searches are deleted together.

## Your contact details and AI

Your name, email address, phone number, postal address and personal links are extracted
locally and are never sent to any AI provider. Only the rest of the resume text (skills,
experience, education) may be sent to an optional AI provider to improve parsing, and the
app keeps working without AI.

## Third parties

- Google, for sign-in (OAuth). We receive only your subject ID, email and name.
- Optional AI providers (Groq, Cloudflare Workers AI, OpenRouter, Google Gemini), which
  receive the PII-stripped resume text described above.
- Public job-board APIs (Greenhouse, Lever, Adzuna), which receive only search keywords and
  locations — never your resume or contact details.
- An email provider, only if email digests are enabled later; it receives your email address
  and search results.

## Your choices

Sign out at any time from the header. Delete your account and all associated data from the
Account page; the deletion is permanent and immediate.
