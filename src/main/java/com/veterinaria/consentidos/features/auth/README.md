# Auth Feature

Google sign-in and Redis-backed session cookies for Consentidos.

## Browser contract

- Login with Google `idToken` → opaque `HttpOnly` session cookie (`SameSite=Strict`).
- Only login sets the credential cookie. It has no `Max-Age` or `Expires`; Redis enforces session expiry. Browser session restore may retain session cookies.
- JSON never includes `accessToken` / `refreshToken`.
- CSRF uses the **Custom Request Header** pattern: `X-Token-CSRF: 1` (not Synchronizer Token, not Double Submit Cookie).
- Refresh and logout use the cookie + that header.
- Refresh rotation happens **only on the server** (Redis); `POST /api/auth/refresh` stays exposed for the SPA.
- Refresh extends expiry in Redis (capped by absolute lifetime from login `issuedAt`) and returns `sessionExpiresAt` without `Set-Cookie`, so a delayed refresh response cannot overwrite a newer login cookie. Existing persistent cookies keep their original browser expiry until the next login.
- Probe: `GET /api/auth/session` → `200` when authenticated, `401` when not.
- The probe reuses the session validated by the authentication filter, with one Redis lookup and one active-user lookup per authenticated probe.
- Other `/api/**` routes (e.g. `/api/persons`) require a valid session cookie (filter); mutators also need CSRF.
- A rejected session returns `401` without changing the cookie, so a delayed response cannot erase a newer login cookie. Logout still clears it.

Normative docs: workspace `specs/003-auth-session-cookie/contracts/auth-session.md`, `.cursor/rules/features/auth.mdc`.

## Storage

| Concern | Store |
|---------|--------|
| Sessions + login attempts | **Redis only** (all profiles; Redis Cloud or compose `redis`) |
| Auth users | PostgreSQL (`dev`+); in-memory pre-registered list (`local` only) |

There is no in-memory session or attempt adapter.

## Endpoints

| Method | Path | Auth |
|--------|------|------|
| `POST` | `/api/auth/login` | Public |
| `POST` | `/api/auth/refresh` | Cookie + CSRF |
| `POST` | `/api/auth/logout` | CSRF (cookie optional) |
| `GET` | `/api/auth/session` | Cookie required |

## Main types

- Use cases: `LoginWithGoogleUseCase`, `RefreshSessionUseCase`, `LogoutUseCase`, `GetAuthSessionUseCase`
- Outcome: `AuthSessionOutcome` (`sessionId`, `sessionExpiresAt`)
- Adapters: `RedisRefreshTokenSessionRepositoryAdapter`, `RedisLoginAttemptRepositoryAdapter`, Google/JWT/Postgres or in-memory users

## Configuration

See `backend/.env.example`: `AUTH_REDIS_*` (required), session cookie, CSRF, Google, `AUTH_TOKEN_*_TTL_SECONDS` (idle/sliding), `AUTH_SESSION_ABSOLUTE_TTL_SECONDS` (max lifetime from login). No JJWT dependency (cookie + Redis only).
