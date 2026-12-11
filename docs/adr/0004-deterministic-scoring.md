# ADR-0004: Deterministic scoring — the LLM never ranks

Status: accepted (Stage A, kept in Stage B).

## Context

Job results must be explainable ("score, matched and missing skills; same
input, same score" — acceptance criterion 5) and must respect hard rules:
country scoping with the user's state ranked higher, freshness windows, and
experience-level filtering (a fresher never sees 2+ year roles unless they
opt in). An LLM ranker would be non-deterministic, untestable, and could
leak PII into ranking.

## Decision

`matching-service` scores with fixed deterministic code: skill overlap
against the edited profile, location tier (user's state/cities first, then
country, remote rules), freshness, and experience fit. The LLM, where used
at all, only helps parse the resume into a profile the user reviews and
edits; the edited profile — not the raw parse — drives search queries and
scores. Generic titles ("Software Engineer 1") are fine when skills match.

## Consequences

- Scores are reproducible and unit-testable; acceptance criteria 4, 5, 9, 10
  are enforced by code and tests, not prompts.
- Improving ranking means changing tested code, never a prompt tweak.
- Phase 2's tailor agent (click-triggered only) must not change scores.
