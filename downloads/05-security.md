# 5. Security

## What is in place

| Area | How |
|------|-----|
| Passwords | Salted PBKDF2-HMAC-SHA256 (120,000 iterations). Login compares against a dummy hash when the username is unknown, so a wrong username and a wrong password look and take the same. |
| Sessions | New session on login (prevents session fixation); `logout` invalidates it. Timeout 30 minutes (`web.xml`). |
| Page access | `AuthFilter` sends visitors without a session to `login.html` and marks protected pages `no-store`. |
| API access | `ApiAuthFilter`: every `/api/*` call needs a session or a valid JWT. New API servlets are covered automatically. |
| JWT | HS256 only (the header must match exactly, so `alg: none` and algorithm swaps fail), constant-time signature check, 15-minute expiry, no role inside the token. |
| Always fresh | The user is re-read from the database on every request, so a deleted user or changed role is effective immediately, even with a still-valid token. |
| Refresh tokens | Random, single use (rotated), stored only as a SHA-256 hash, revocable. |
| Permissions | Checked **in the servlets**, not just hidden in the UI. Admin: everything. Teacher: only their own courses/modules. Student: published courses only. |
| No ID guessing | Notification queries always include the owner's id; another user's id answers `404`. A course you cannot see answers `404`, not `403`. |
| Cross-site requests (CSRF) | `POST`/`DELETE` with the session need the header `X-Requested-With`, which other websites cannot add. Bearer-token requests are exempt (browsers never send that header by themselves). |
| WebSocket | Authenticated by a one-time, 30-second ticket obtained through an authenticated `POST`, not by cookie, so other sites cannot open a socket as the user. Limits: 5 connections per user, 1 KB messages, 10-minute idle timeout. Sign-out closes the user's sockets. |
| XSS | Rich text is cleaned server-side with a jsoup allow-list. The front end puts every other piece of server data into the page with `.text()`. Notification links must be relative in-app paths. |
| Roles | `ADMIN` cannot be self-registered; the registration form only accepts roles flagged `self_registrable`. |
| Input | Length limits on titles, descriptions, positions, notification text; unknown enum values rejected. JPA uses bound parameters (no string-built SQL). |
| Data | Soft delete keeps records recoverable; a deleted user cannot sign in or use an old token. |

## Not done yet (be aware before going live)

1. **No rate limiting or lockout** on `/login`, `/register`, `/api/token`. Put a limiter in front (reverse proxy) or add one.
2. **HTTPS and cookie flags.** Nothing forces HTTPS. Set the session cookie `Secure`, `HttpOnly` and `SameSite` in `web.xml`
   (`<cookie-config>`), and serve over HTTPS (also needed for `wss://`).
3. **Content-Security-Policy and Subresource Integrity.** Pages load scripts from CDNs without SRI hashes and without a CSP.
   Self-hosting the libraries or adding SRI would close this.
4. **JWT secret.** Set `LMS_JWT_SECRET` (32+ characters). With the random fallback, tokens stop working on every restart and across servers.
5. **Single instance.** WebSocket connections and tickets are in memory. More than one server needs a shared backplane.
6. **Email is not verified**, and password rules are only "at least 8 characters".
7. **Sign-out and tokens.** Signing out ends the session and closes sockets, but an already-issued access token works until it
   expires (up to 15 minutes) and refresh tokens stay valid until revoked (`/api/token/revoke`). Call `revokeAllForUser` on
   password change or account removal.
8. **Admin promotion is manual** (database update). There is no admin screen for users or roles yet.
9. **HTML sanitizer:** it was written against jsoup's documented API and tested only with a stand-in for jsoup. Run it
   once against the real library (try `<script>`, `onerror=`, `javascript:` links) before trusting it.
