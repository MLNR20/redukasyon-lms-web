# 3. API reference

Base path is the web app's context path (for example `http://localhost:8080/lms_redukasyon/`). All responses are JSON
(`Cache-Control: no-store`); errors look like `{"error":"message"}`.

## Authentication for API calls

Every `/api/*` URL needs one of:

* the **login session** cookie (what the web pages use), or
* a header `Authorization: Bearer <accessToken>` (what other programs use; get one below).

Without either: `401`. `POST`/`DELETE` calls made with the session cookie must also send `X-Requested-With: XMLHttpRequest`
(jQuery does this for you); calls made with a Bearer token do not need it.

Common statuses: `400` bad input, `401` not signed in, `403` signed in but not allowed (or missing the header above),
`404` not found **or not visible to you**, `500` unexpected.

## Sign-in and tokens

| Request | Fields | Result |
|---------|--------|--------|
| `POST /login` | `username`, `password` (form) | Session cookie, redirect to `dashboard.html` (or back to `login.html?error=...`) |
| `/logout` | | Ends the session, redirect to `login.html` |
| `POST /register` | `firstName`, `lastName`, `username`, `email`, `userType` (`STUDENT`/`TEACHER`), `password`, `confirmPassword` (form) | Redirect to `login.html`, or back to `register.html?error=...` |
| `POST /api/token` | `username`, `password` | `{"accessToken","tokenType":"Bearer","expiresIn":900,"refreshToken","refreshExpiresInDays":7}` or `401` |
| `POST /api/token/refresh` | `refreshToken` | A new pair (the old refresh token stops working) or `401` |
| `POST /api/token/revoke` | `refreshToken` | `{"revoked":true|false}` |

`/api/token`, `/api/token/refresh` and `/api/token/revoke` are the only public API URLs.

Example:

```bash
curl -s -X POST http://localhost:8080/lms_redukasyon/api/token -d "username=tina" -d "password=..."
curl -s http://localhost:8080/lms_redukasyon/api/courses -H "Authorization: Bearer <accessToken>"
```

## Who am I

`GET /api/me` -> `{"firstName","lastName","username","role"}` plus `"stats":{"students","teachers","admins"}` for admins.

## Courses (`/api/courses`)

| Request | Rules | Result |
|---------|-------|--------|
| `GET /api/courses` | Admin: all. Teacher: published + own drafts. Student: published. | Array of courses with a short `excerpt` |
| `GET /api/courses?id=5` | Same visibility, else `404` | One course with the full `description` (HTML) |
| `POST /api/courses` | Teacher or admin. No `id` creates (you become the owner); with `id` updates (owner or admin only). | The saved course (`201` / `200`) |
| `DELETE /api/courses?id=5` | Owner or admin | `{"deleted":true}` (soft delete) |

`POST` fields: `id` (optional), `title` (required, max 200), `description` (HTML, max 100,000, cleaned on the server),
`status` (`DRAFT`/`ACTIVE`/`ARCHIVED`, default `DRAFT`), `published` (`true`/`on`), `teacherId` (**admin only**: must be an
active teacher or admin). An archived course cannot be published.

A course looks like: `{"id","title","published","status","teacherId","teacherName","canEdit","dateUpdated"}` plus
`excerpt` (list) or `description` (single). `canEdit` tells the UI what to show; the server still checks every write.

## Modules (`/api/modules`)

A module follows its course's rules.

| Request | Rules | Result |
|---------|-------|--------|
| `GET /api/modules?courseId=3` | Anyone who can see the course | Modules in order |
| `GET /api/modules?id=9` | Same | One module |
| `POST /api/modules` | Course owner or admin | Saved module (`201` / `200`) |
| `DELETE /api/modules?id=9` | Course owner or admin | `{"deleted":true}` |

`POST` fields: `courseId` (to create), `id` (to update), `title` (required, max 200), `description` (HTML), `position`
(1-10000; blank = last when creating, unchanged when updating). A module cannot move to another course.
A module: `{"id","courseId","title","position","description","canEdit"}`.

## Teachers

`GET /api/teachers` (admin only) -> `[{"id","name","role"}]` of active teachers and admins, for the "assign to" picker.

## Notifications (`/api/notifications`)

Always the caller's own notifications; another user's id gives `404`.

| Request | Result |
|---------|--------|
| `GET /api/notifications?limit=20` (max 100) | `{"unread":3,"notifications":[{"id","type","title","message","link","read","dateCreated"}]}`, newest first |
| `POST /api/notifications` with `action=read&id=5` | `{"unread":n}` |
| `POST /api/notifications` with `action=readAll` | `{"unread":0}` |
| `DELETE /api/notifications?id=5` | Dismiss; `{"unread":n}` |
| `POST /api/notifications/negotiate` | `{"ticket":"...","expiresIn":30}` for the WebSocket |

`link` is either `null` or a relative path inside the app (for example `course.html?id=3`).

## WebSocket `/ws/notifications?ticket=...`

Connect with a fresh ticket (one use). A missing, wrong, used or expired ticket is closed with code `1008`.

Server to client:

| Message | When |
|---------|------|
| `{"type":"ready","unread":3}` | Right after connecting |
| `{"type":"notification","unread":4,"notification":{...}}` | A new notification arrived |
| `{"type":"unread","unread":2}` | The count changed (read or dismissed elsewhere) |
| `{"type":"pong"}` | Reply to ping |

Client to server (max 1 KB, otherwise the socket closes with `1009`): `{"action":"ping"}`,
`{"action":"markRead","id":5}`, `{"action":"markAllRead"}`. Anything else is ignored.
