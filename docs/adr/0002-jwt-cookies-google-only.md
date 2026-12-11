# ADR-0002: Google-only login, JWTs in httpOnly cookies

Status: accepted (A10/B2).

## Context

The app is multi-user: profiles, searches and digests are per-user data.
Options were server sessions, passwords+JWT in localStorage, or OAuth2/OIDC
with cookie-carried tokens. The spec forbids passwords and other providers.

## Decision

- Only Google sign-in (OAuth2/OIDC, PKCE). No passwords, no other providers.
- auth-service issues a short-lived JWT access token and a rotating refresh
  token, both **only** in `httpOnly; Secure; SameSite` cookies — never in
  localStorage, never in response bodies. Refresh tokens are stored hashed
  (SHA-256) so logout revokes them.
- Every protected endpoint requires a valid JWT; the user id comes only from
  `OwnerResolver` (the validated token/context), never from a request
  parameter. Cross-user access is 404, not 403.
- Local development uses a fake `/dev/login` (dev profile only) that mints
  the same cookie pair, so the real login flow is the only code path tested.

## Consequences

- XSS cannot steal tokens; CSRF is handled by requiring a custom header
  (`X-Requested-By`) on state-changing requests plus `SameSite` cookies.
- No account-recovery surface to secure; Google owns credentials.
- The gateway validates the access token and relays it as a Bearer token to
  services, which re-validate against the JWKS endpoint.
