# Authentication setup (A10)

Sign-in is Google-only, handled by the server with Spring Security's OAuth2 Client
(authorization code flow + PKCE). The browser never touches Google's JavaScript SDK and no
tokens are kept in `localStorage`. Google is never called by the tests (mocked OIDC user +
real login-initiation redirect).

## 1. Create the Google OAuth client

1. In [Google Cloud Console](https://console.cloud.google.com/), create (or pick) a project.
   Google recommends separate projects for test and production.
2. **APIs & Services → OAuth consent screen**: choose **External**, fill in the app name,
   support email and developer contact. Scopes: `openid`, `email`, `profile` only
   (the "Sign in with Google" basic scopes).
3. **APIs & Services → Credentials → Create credentials → OAuth client ID** of type
   **Web application**. Add these **Authorized redirect URIs** (exact match, including
   scheme and trailing characters — Google requires HTTPS except on `localhost`):
   - Production: `https://YOUR-DOMAIN/api/auth/callback/google`
   - Local dev through the Vite proxy: `http://localhost:5173/api/auth/callback/google`
   - Local dev against the backend directly: `http://localhost:8080/api/auth/callback/google`
4. Copy the client ID and secret into the environment (never into git):

   ```dotenv
   GOOGLE_CLIENT_ID=...
   GOOGLE_CLIENT_SECRET=...
   ```

### Consent screen status and test users (verified 2026-12-11)

While the consent screen is in **Testing** status, only listed test users (up to 100) can
sign in, and refresh tokens expire after 7 days. However, Google's documentation has an
exception: apps that request only the basic sign-in scopes (`openid`/`email`/`profile`)
can admit any user without an allowlist and without the 7-day expiry, and normally need no
verification review. Publishing the consent screen (which requires domain verification for
the homepage/privacy URLs) removes the question entirely; do that before public launch.

## 2. Environment variables

| Variable | Meaning |
|---|---|
| `APP_BASE_URL` | The only CORS origin and the post-login redirect target, e.g. `https://your-domain` or `http://localhost:5173` for local dev |
| `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` | From step 1 |
| `JWT_ISSUER` | `iss` claim of access tokens (default `jobpulse`) |
| `JWT_AUDIENCE` | `aud` claim (default `job-finder`; anything else is rejected) |
| `JWT_PRIVATE_KEY_PATH` / `JWT_PUBLIC_KEY_PATH` | PEM files for RS256 signing (see below) |
| `COOKIE_DOMAIN` | Optional `Domain` attribute for the token cookies; leave empty for host-only cookies |

## 3. RSA keys for access tokens

Access tokens are RS256 JWTs (15 minutes, `iss`, `aud=job-finder`, `sub`=user UUID, `email`,
`iat`, `exp`, `jti`, header `kid`). Generate a 2048-bit pair once and mount the files where
the paths above point:

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem
openssl req -new -x509 -key jwt-private.pem -out jwt-public.pem -days 3650 -subj "/CN=jobpulse"
```

Both paths must be set together. If neither is set, the app generates an ephemeral key pair
at startup (`shortcut:` in `RsaKeys`) — tokens die on restart, so set the paths everywhere
except throwaway local runs.

## 4. How a sign-in works

1. The Login page links to `GET /api/auth/login/google`. Spring Security redirects to Google
   with `code_challenge` (PKCE S256, `ClientSettings.requireProofKey(true)`), scopes
   `openid email profile` and `redirect_uri=<APP_BASE_URL>/api/auth/callback/google`.
2. Google redirects back to `GET /api/auth/callback/google?code=...`; the server exchanges
   the code and loads the OIDC user.
3. The user is accepted only when `email_verified` is true; otherwise the browser is sent to
   `/login?error=unverified-email` and no account is created.
4. The user is upserted by `google_sub` (never by email) in `app_user`, storing only
   `google_sub`, `email`, `name`, `created_at`, `last_login_at`.
5. Two httpOnly `Secure` cookies are set and the browser is redirected to `APP_BASE_URL`:
   - `access_token` — RS256 JWT, 15 min, `Path=/api`, `SameSite=Lax`.
   - `refresh_token` — opaque random value, 14 days, `Path=/api/auth`, `SameSite=Strict`;
     only its SHA-256 hash is stored (`refresh_token.token_hash`).

## 5. Refresh, logout, deletion

- `POST /api/auth/refresh` rotates the refresh token on every use (the presented token is
  revoked and a new pair issued). Reusing an already-rotated token revokes the whole token
  family and returns 401. Cookies are cleared on failure.
- `POST /api/auth/logout` revokes the whole family and clears both cookies. It is idempotent.
- `DELETE /api/me` deletes the user, all refresh tokens, all resume profiles and (from A11)
  saved searches in one transaction, and clears the cookies. A transactional outbox event
  (`user.deleted`) is a Stage B concern (B3).
- Every protected resource is owned by the JWT subject (`OwnerResolver`); another user's id
  returns 404, never 403.
- State-changing `/api/**` requests must carry `X-Requested-By: job-finder` and, when an
  `Origin` header is present, it must equal `APP_BASE_URL` (missing `Origin` is allowed for
  non-browser Bearer-token calls). Violations return 403 `application/problem+json`.

## 6. Local development login

With the backend started under the `dev` Spring profile (`--spring.profiles.active=dev`),
`GET /dev/login?email=you@example.com&name=You` signs in as a local-only user
(`google_sub = dev:<email>`) and sets the same cookies. It does not exist in any other
profile (tested). Enable it only on your own machine; the Vite dev proxy forwards `/dev`.
