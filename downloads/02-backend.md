# 2. Backend

## Starting up

1. `RoleSeeder` (a `@WebListener`) runs when the app starts and creates any missing built-in role. It also closes the
   JPA factory when the app stops.
2. The first use of `JPAUtil` runs `DatabaseInitializer.ensureDatabaseExists()` and then builds the
   `EntityManagerFactory` for the persistence unit `LMS_PU`.

## Repositories (`repositories/`)

`GenericRepository<T extends BaseEntity>` is the base class. Each call opens its own `EntityManager` (and its own
transaction for writes), so repositories are stateless and safe to share.

| Method | What it does |
|--------|--------------|
| `save(entity)` | Insert (no id) or update (has id); returns the saved copy |
| `findById`, `existsById`, `findAll()`, `findAll(page, size)` | Active rows only |
| `findOneBy(attr, value)`, `findAllBy(attr, value)` | Active rows matching one attribute |
| `softDelete(id)` / `softDelete(entity)`, `restore(id)` | Flag / unflag a row |
| `findByIdIncludingDeleted`, `findOneByIncludingDeleted`, `findAllDeleted` | Include or isolate deleted rows |
| `count()`, `countActive()`, `countActiveBy`, `countDeleted()`, `countAll()` | Totals |
| `inEntityManager(...)`, `inTransaction(...)` (protected) | For a subclass's own queries |

Per-entity classes add what only they need:

| Class | Extra methods |
|-------|---------------|
| `RoleRepository` | `findByName`, `findByNameIncludingDeleted` |
| `UserRepository` | `findByUsername`, `findByEmail` (and `...IncludingDeleted`), `findActiveByRoleNames(...)` |
| `CourseRepository` | `findPublished`, `findByStatus`, `findVisibleTo(userId)` (published + the user's own drafts) |
| `ModuleRepository` | `findByCourse(courseId)` ordered by position, `nextPosition(courseId)` |
| `RefreshTokenRepository` | `issue`, `findActive`, `rotate`, `revoke`, `revokeAllForUser`, `softDeleteExpired` |
| `NotificationRepository` | `findRecent`, `countUnread`, `markRead`, `markAllRead`, `dismiss` (all scoped to one user id) |

## Servlets and filters (`web/`)

| Class | URL | Purpose |
|-------|-----|---------|
| `LoginServlet` | `POST /login` | Checks username + password, starts the session, redirects to the dashboard |
| `LogoutServlet` | `/logout` | Ends the session and closes the user's notification sockets |
| `RegisterServlet` | `POST /register` | Public sign-up (student or teacher); notifies admins |
| `MeServlet` | `GET /api/me` | The signed-in user (and head counts for admins) |
| `TokenServlet` | `POST /api/token`, `/refresh`, `/revoke` | JWT for API clients |
| `CourseServlet` | `/api/courses` | Courses: list, read, create/update, soft delete |
| `ModuleServlet` | `/api/modules` | Modules of a course |
| `TeacherServlet` | `GET /api/teachers` | Who a course can be assigned to (admin only) |
| `NotificationServlet` | `/api/notifications`, `/negotiate` | Your notifications over HTTP; WebSocket ticket |
| `NotificationSocket` | `ws /ws/notifications` | Live push |
| `AuthFilter` | the HTML pages | Redirects to login without a session |
| `ApiAuthFilter` | `/api/*` | 401 unless session or JWT (except `/api/token...`) |

Helpers: `Auth` (current user, role and ownership rules, CSRF check), `Json` (string escaping),
`NotificationHub`, `NotificationService`.

### The rules live in `Auth`

* `currentUser(req, users)`: the user from `Authorization: Bearer <jwt>` if that header exists, otherwise from the
  login session. Always read from the database, so a deleted user or changed role takes effect immediately. The result
  is cached on the request.
* `canView(user, course)`: admins always; everyone else only published courses; the owner always sees their own.
* `canEdit(user, course)`: admins, or a **teacher who owns** the course. Modules follow their course.
* `isAjax(req)`: the CSRF check for POST/DELETE (see the security guide).

A course you may not see answers **404** (not 403), so its existence is not revealed.

## Authentication

* **Browser pages** use the HTTP session created by `LoginServlet` (attribute `userId`).
* **API clients** call `POST /api/token` and then send `Authorization: Bearer <accessToken>`.
  * `JwtService` signs HS256 tokens with only `sub` (user id), `iat`, `exp`. Access tokens last 15 minutes.
  * Verification only accepts the exact header `{"alg":"HS256","typ":"JWT"}`, compares the signature in constant time and
    checks expiry. The role is **not** in the token.
  * A **refresh token** (random, single use, 7 days, stored hashed) trades for a new pair at `/api/token/refresh`.
* Passwords: `PasswordHasher` = salted PBKDF2-HMAC-SHA256, 120,000 iterations, format `pbkdf2$iterations$salt$hash`.

## Notifications (the "SignalR" part)

SignalR is a .NET library; this is the same idea on plain WebSockets:

```
browser                                  server
  | POST /api/notifications/negotiate ->   NotificationHub.issueTicket(userId)   (one-time, 30 s)
  | <- {"ticket": "..."}                    
  | open ws://.../ws/notifications?ticket=...
  |                                        NotificationSocket.onOpen: consume ticket -> register connection
  | <- {"type":"ready","unread":3}
  |            (something happens: registration, course published, course assigned ...)
  |                                        NotificationService.notifyUser(...) saves it, then
  | <- {"type":"notification", ...}        NotificationHub.sendToUser(...) pushes to every open tab
  | -> {"action":"markRead","id":5}        updates the DB, pushes {"type":"unread"} to the user's other tabs
```

* The **ticket**, not a cookie, authenticates the socket. A malicious website cannot open a socket as a signed-in user
  because it cannot make the authenticated `POST` that creates a ticket. JWT-only clients work too.
* Limits: 5 connections per user (the oldest is closed), messages from the client max 1 KB, idle connections close after
  10 minutes (the page pings every 4).
* If WebSockets cannot connect, the page **falls back to polling** `GET /api/notifications` every 30 seconds.
* Who gets notified today: admins when someone **registers**; admins when a course is **published**; a teacher when a
  course is **assigned** to them. Add more by calling `NotificationService.notifyUser / notifyAdminsQuietly`.
  The "quietly" versions never throw, so a failed notification cannot break the action that caused it.
* The hub keeps connections **in memory**: one server instance only. Several instances would need a shared backplane
  (for example Redis pub/sub), as SignalR does.

## Cancellation tokens (`util/`)

A Java version of .NET's `CancellationToken`: **cooperative cancellation** for work that may need to stop early
(a timeout, a user pressing cancel, a connection dropping).

* `CancellationTokenSource` owns the token and is the only thing that can cancel it: `cancel()`, `cancelAfter(time)`,
  or `new CancellationTokenSource(30, TimeUnit.SECONDS)`. Close it when the work is done (try-with-resources).
* `CancellationToken` is what workers receive. They check `isCancellationRequested()`, call
  `throwIfCancellationRequested()` (throws the unchecked `OperationCancelledException`) at safe points, wait with
  `awaitCancellation(timeout, unit)`, or `register(callback)` to release something the moment it is cancelled.
  `CancellationToken.NONE` means "never cancelled".
* `CancellationTokenSource.createLinked(a, b)` cancels when **any** parent is cancelled (for example "client left" or
  "took too long"). Callbacks run exactly once, even when registration and cancellation race.

Where it is used today: `GenericRepository.forEachActive(batchSize, token, action)` walks every active row a batch
at a time (following the id, so changes during the walk do not skip or repeat rows) and stops with
`OperationCancelledException` when the token is cancelled:

```java
try (CancellationTokenSource source = new CancellationTokenSource(30, TimeUnit.SECONDS)) {
    users.forEachActive(100, source.getToken(), user -> export(user));
} catch (OperationCancelledException e) {
    // stopped early (timeout); rows already handled stay handled
}
```

Cancellation is only checked between rows and batches; it does not interrupt a database call that is already running.

## Configuration (environment variables or `-D` system properties)

| Name | Meaning |
|------|---------|
| `LMS_DB_URL` | JDBC URL, overrides `persistence.xml` |
| `LMS_DB_USER`, `LMS_DB_PASSWORD` | SQL authentication. When `LMS_DB_USER` is set, `integratedSecurity=...` is removed from the URL automatically (it would override the login). Without it, the URL's own settings apply. |
| `LMS_JWT_SECRET` (or `lms.jwt.secret`) | JWT signing key, **at least 32 characters**. Without it a random key is used and tokens die on restart. |
