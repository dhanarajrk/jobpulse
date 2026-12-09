## 20. Authentication (Google login)

### 20.1 Flow
- Server-side authorization code flow with PKCE, implemented in auth-service with Spring Security OAuth2 Client. Scopes: `openid email profile`. Accept the login only if `email_verified` is true.
- `docs/auth.md` explains how to create the Google OAuth client, the redirect URIs, and the consent screen. **VERIFY** in Google's documentation: HTTPS is required for production redirect URIs (localhost is allowed for development), and an app on the consent screen's "Testing" status only admits listed test users until it is published (basic scopes normally need no verification review).
- Tests never call Google. They use a test issuer or mocked OIDC.

### 20.2 Users
- Upsert by `google_sub` (the stable id), never by email. Store only `google_sub`, email and name. No passwords, no other providers, no account linking.

### 20.3 Tokens and cookies
- Access token: JWT signed with RS256, 15 minutes, claims `iss`, `aud=job-finder`, `sub` (user UUID), `email`, `iat`, `exp`, `jti`, header `kid`. Keys are an RSA 2048 pair from files; the public key is published as JWKS on the internal network; rotation steps are in the runbook.
- Refresh token: opaque random value, 14 days, stored only as a SHA-256 hash, rotated on every use, with reuse detection (reuse of an old token revokes the whole family).
- Cookies: `access_token` (HttpOnly, Secure, SameSite=Lax, Path=/api) and `refresh_token` (HttpOnly, Secure, SameSite=Strict, Path=/api/auth). Tokens are never placed in localStorage or in URLs.

### 20.4 Validation
- The gateway and every service validate signature, `iss`, `aud` and `exp` with a cached JWKS. Services trust `sub` only from a validated token, never from a header or body.
- The gateway reads the cookie and relays it to services as `Authorization: Bearer`. Calls triggered by the system (no user) use `X-Internal-Key` plus `X-On-Behalf-Of: {userId}` on `/internal/**` only.

### 20.5 Authorization
- Every resource has an `owner_id`. Every read, write, delete, stream and download checks `owner_id == sub`. A mismatch returns 404. This is implemented through the `OwnerResolver` introduced in task A1 (anonymous session id before login, the JWT subject after A10). No other code may read the cookie or user id directly.

### 20.6 CSRF and CORS
- CORS allows only `APP_BASE_URL`, with credentials. Every POST, PUT, PATCH and DELETE must carry `X-Requested-By: job-finder` (browsers cannot add it cross-site without a CORS preflight, which is refused). The server also checks the `Origin` header on those requests.

### 20.7 Account deletion
- `DELETE /me` deletes the user and refresh tokens and records a `user.deleted` event in the same transaction (transactional outbox, section 21.5). Resume-service, notification-service and job-aggregator purge that user's data when they receive it.

### 20.8 Development
- A `/dev/login` endpoint exists only under the `dev` Spring profile and a test asserts it is absent in `prod`.
