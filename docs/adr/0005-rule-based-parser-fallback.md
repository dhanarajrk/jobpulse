# ADR-0005: Rule-based resume parser is the guaranteed path; LLM is optional

Status: accepted (Stage A).

## Context

Parsing must work with no AI key and no network (acceptance criterion 1),
while an LLM (free tiers) can improve extraction quality when available
(criterion 2). Contact details must never reach an LLM (criteria 2/15), and
uploaded files must be deleted after extraction, with resume text never logged.

## Decision

- The rule-based parser always runs and always produces an editable profile;
  it is the fallback for every failure mode (no key, provider down, timeout,
  invalid JSON, unknown locations).
- With at least one key, the provider chain (Groq → Cloudflare Workers AI →
  OpenRouter → Gemini) is tried first; a failing provider falls through to
  the next, and any failure silently falls back to the rule-based profile.
- PII (name, email, phone, street address, personal links) is stripped
  locally before any outbound call — city/state/country are kept — and
  contact details are restored from the local extractor afterwards. A test
  verifies no contact detail appears in outbound requests.
- Uploads are parsed in a bounded thread pool with a timeout; the file is
  deleted right after text extraction (PDFBox/POI, magic-byte checked).

## Consequences

- `AI_ENABLED=false` (or unset keys) is a fully supported configuration.
- Deterministic, offline-testable parsing; AI quality differences can never
  break the flow, only improve the first draft the user edits anyway.
