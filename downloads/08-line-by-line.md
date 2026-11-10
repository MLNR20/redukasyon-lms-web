# Backend, line by line (simple version)

Plain-English walkthrough of every Java file, grouped by feature (see [`07-feature-map.md`](07-feature-map.md)). Paths are the **current** ones, under `src/main/java/com/mycompany/lms_redukasyon/`. Line numbers match the files as they are today.

Not covered: the Quiz and module-content files (`Quiz*`, `ModuleContent*`, `Api`, `ContentType`, `QuestionType`). Another session is still writing them. The front end is in [`09-frontend-line-by-line.md`](09-frontend-line-by-line.md).

## Words used below

| Word | Meaning |
|---|---|
| **Entity** | A Java class that is saved as a database table. One object = one row. |
| **Repository** | A class that reads and writes one table. |
| **Servlet** | A class that answers one URL (like `/api/courses`). |
| **Filter** | A class that runs *before* a servlet, for many URLs. It can stop the request. |
| **Soft delete** | A "deleted" row is not removed. It gets `deleted = true` and is hidden from normal reads. |
| **JWT** | A signed text token that proves who you are, for API clients (not browsers). |
| **Session** | The server remembering a browser after login, using a cookie. |

## The path of one request

```
Browser -> AuditFilter -> ApiAuthFilter / AuthFilter -> a Servlet -> a Repository -> SQL Server
              (log it)      (are you signed in?)         (rules)      (read/write)
```

---

# 1. common: shared building blocks

## `models/BaseEntity.java`: columns every table has

| Lines | What it does |
|---|---|
| 22-23 | `@MappedSuperclass`: this is not a table itself. Its fields are copied into each child's table (`users`, `courses`, ...). `abstract` so nobody creates one directly. |
| 25-27 | `id`: the primary key. `IDENTITY` lets SQL Server count 1, 2, 3... by itself. |
| 29-30 | `dateCreated`: set once, never changed (`updatable = false`). |
| 32-33 | `dateUpdated`: changes on every save. |
| 35-36 | `deleted`: the soft-delete flag. Starts `false`. |
| 38-39 | `dateDeleted`: when it was soft-deleted. Empty if not. |
| 41-46 | `@PrePersist`: JPA runs this just before the first insert. It stamps created and updated with "now". |
| 48-51 | `@PreUpdate`: JPA runs this before each update. It stamps updated with "now". |
| 53-75 | Getters (and `setId`). There are no setters for the dates, so they cannot be faked. |
| 77-81 | `markDeleted()`: sets `deleted = true` and the delete time. |
| 83-87 | `markRestored()`: the reverse. |

## `repositories/GenericRepository.java`: save / find / count / soft-delete for any entity

`<T extends BaseEntity>` means "works for any table". Each child (`UserRepository`, ...) just says which entity it handles.

| Lines | What it does |
|---|---|
| 35-39 | Remembers which entity class it works on. |
| 44-52 | `save`: no id yet -> `persist` (insert). Has an id -> `merge` (update). |
| 57-63 | `findById`, `existsById`: return nothing if the row is soft-deleted. |
| 66-78 | `findAll()`, paged `findAll(page, size)`, `count()`. Only active rows. |
| 92-115 | `forEachActive`: runs your code on every active row, in batches. It checks the cancel token before each batch and row. Paging by "id greater than last id" means rows added or deleted mid-run do not confuse it. |
| 120-143 | Counting helpers: active, active with a matching column, deleted only, all. |
| 146-153 | `findOneBy("column", value)` and `findAllBy(...)`: simple "where column = value" lookups. |
| 157-175 | The same reads but including deleted rows, plus `findAllDeleted()` (the recycle bin). |
| 184-198 | `softDelete(id)`: load the row, call `markDeleted()`. Returns `false` if missing or already deleted. |
| 205-214 | `restore(id)`: the reverse. |
| 218-227 | Private helpers `find` and `firstOf`. |
| 230-246 | `query(...)`: builds "where deleted = false [and column = value] order by id", adds paging if asked, runs it. |
| 248-256 | `countWhere(...)`: the same idea for counts. |
| 258-268 | `predicates(...)`: builds the `deleted = false` and `column = value` conditions. |
| 271-278 | `inEntityManager`: open a database connection object, run your code, always close it. For reads. |
| 281-297 | `inTransaction`: same, but wrapped in a transaction. Success -> commit. Error -> rollback and rethrow. For writes. |

## `web/Json.java`

| Lines | What it does |
|---|---|
| 4-8 | Utility class, no instances. |
| 10-28 | `quote(text)`: turns text into a safe JSON string. Escapes `"`, `\`, new lines, tabs, and other control characters. Used everywhere because Tomcat has no JSON library. |

## `security/HtmlSanitizer.java`: cleans rich-text HTML

| Lines | What it does |
|---|---|
| 14-28 | The allow-list. Only these tags are kept (`p`, `strong`, `ul`, `a`, ...). Only `href` on links, `class` on a few tags. Links may only use `http`, `https`, `mailto`. Every link gets `rel="noopener noreferrer"` and `target="_blank"`. Anything else (scripts, `onclick`, iframes) is removed. |
| 34-36 | `plainText`: strips tags, returns just the text (used for list excerpts). |
| 42-48 | `clean`: empty or blank -> `null`. Otherwise sanitize, and if nothing visible is left (the editor's empty value `<p><br></p>`) -> `null`. |

## `util/`: cancelling long jobs (like .NET's CancellationToken)

Used only by `GenericRepository.forEachActive`. Idea: the owner holds a *source*, the worker only sees the *token*.

| File | Plain explanation |
|---|---|
| `OperationCancelledException` (7-13) | The error thrown when a job was cancelled. Unchecked, so it passes through lambdas. |
| `CancellationToken` (32-140) | Lines 37 `NONE` = a token that can never cancel. 40-41 a latch (opens once, on cancel) and a queue of callbacks. 52-54 `isCancellationRequested`. 57-61 `throwIfCancellationRequested`. 69-71 wait until cancelled or timeout. 78-99 `register`: run this code when cancelled (immediately if already cancelled), returns a handle to unregister. 102-117 `cancel` (package-private, only the source can call it): opens the latch once, runs every callback. 119-125 one failing callback does not stop the rest. |
| `CancellationTokenSource` (17-116) | Lines 20 one shared background timer thread. 22 owns the token. 30-32 constructor that auto-cancels after a delay. 38-51 `createLinked`: cancels when *any* given token cancels. 62-65 `cancel`. 68-86 `cancelAfter`: schedule a cancel, replacing an earlier one. 90-103 `close` / `release`: stop the timer, unlink. 105-115 creates the timer as a daemon thread so it never blocks server shutdown. |

---

# 2. database: connecting to SQL Server

## `JPAUtil.java`

| Lines | What it does |
|---|---|
| 9 | One shared `EntityManagerFactory` (the expensive object, built once). |
| 11-15 | Static block, runs once on first use: make sure the database exists, then build the factory from the `LMS_PU` entry in `persistence.xml` plus any overrides. |
| 17-18 | Private constructor: no instances. |
| 20-22 | `getEntityManager()`: a fresh, cheap connection object for one piece of work. |
| 24-28 | `shutdown()`: close the factory (called when the app stops). |

## `DatabaseInitializer.java`: creates the database if it is missing

| Lines | What it does |
|---|---|
| 34-38 | Constants. `SAFE_NAME` allows only letters, digits, underscore, so the name is safe to put in `[brackets]` in SQL. |
| 44-50 | `connectionOverrides`: URL, user and password from environment variables / `-D` flags, so you can change them without rebuilding. |
| 52-57 | `ensureDatabaseExists`: find the URL; none -> warn and stop. |
| 59-68 | Split the URL on `;`. Pull out `databaseName=...`. Rebuild the rest as a "server only" URL. |
| 69-75 | No database name -> nothing to create. Unsafe name -> error. |
| 77-90 | Connect to the server (not the database), ask "does it exist?", and `CREATE DATABASE` if not. |
| 91-93 | Cannot connect? Only log a warning. JPA will show the real error later. |
| 101-117 | `effectiveUrl`: use `LMS_DB_URL` if set, else the one in `persistence.xml`. If a SQL user is set, remove `integratedSecurity` (it would override the user and password). |
| 119-126 | `exists`: runs `SELECT DB_ID(?)`. |
| 128-146 | Reads `persistence.xml` as XML to find the URL property. |
| 148-160 | Small helpers: `putIfSet`, and `setting` (system property first, then environment variable; empty counts as unset). |

## `DatabaseTest.java`

A manual smoke test with a `main`. Seeds roles, saves a user, soft-deletes it, checks it is hidden and in the recycle bin, restores it, then closes JPA. Not part of the web app.

## `META-INF/persistence.xml` (in `src/main/resources`)

| Lines | What it does |
|---|---|
| 5-6 | Persistence unit `LMS_PU`, provider EclipseLink. |
| 7-19 | The list of entity classes. A class not listed here is not a table. (It already includes the new Quiz and ModuleContent entities.) |
| 20 | `exclude-unlisted-classes`: use only that list. |
| 24 | No shared cache, so lists never show stale data. |
| 27-31 | SQL Server driver and default URL (Windows login, `lms_redukasyon` database). |
| 33-37 | `create-or-extend-tables`: create missing tables and columns on start, never drop anything. |

---

# 3. auth: sign in, sign out, register, tokens

## `web/Auth.java`: "who is calling and what may they do"

| Lines | What it does |
|---|---|
| 19 | Name under which the user is cached on the request. |
| 31-41 | `currentUser`: reuse the cached user if present, else look them up and cache. One database hit per request. |
| 43-52 | `resolveUser`: if an `Authorization: Bearer` header exists, **only** that counts (bad token = not signed in). Otherwise use the session cookie. Either way the user is loaded from the database, so a deleted or demoted user loses access at once. |
| 55-61 | `bearerToken`: pull the token out of the header, or `null`. |
| 63-74 | `isAdmin`, `isManager` (admin or teacher), `isTeacher`. |
| 77-79 | `canView(user, course)`: admin sees all; others see published courses or their own. |
| 82-84 | `canEdit(user, course)`: admin any course; teacher only their own. |
| 94-96 | `isAjax`: true if the header `X-Requested-With: XMLHttpRequest` is present (or a Bearer token). A cheap guard against other websites tricking your browser into posting. |

## `web/ApiAuthFilter.java`: locks every `/api/*` URL

| Lines | What it does |
|---|---|
| 20-21 | Runs for all `/api/*`. |
| 23 | Has a `UserRepository` to look users up. |
| 26-34 | Public URL, or a signed-in user -> let the request continue. |
| 36-41 | Otherwise answer `401` with a JSON error. |
| 45-48 | The only public URLs: `/api/token`, `/api/token/refresh`, `/api/token/revoke` (you need them to sign in). |

## `web/AuthFilter.java`: locks the HTML pages

| Lines | What it does |
|---|---|
| 18 | Applies to `dashboard`, `courses`, `course`, `course-form`, `module-form`, `notifications` pages. A new protected page must be added to this list. |
| 27-32 | No session with a user id -> redirect to `login.html`. |
| 34-35 | Adds `no-store` so the back button cannot show a page after sign-out. |

## `web/LoginServlet.java`: the login form (`/login`)

| Lines | What it does |
|---|---|
| 20 | Name of the session attribute holding the user id. |
| 28 | A pre-made fake hash. Checked when the username does not exist, so wrong-username and wrong-password take the same time. |
| 33-35 | GET -> back to `login.html`. |
| 40-41 | Read username (trimmed) and password. |
| 43-52 | Look up the active user (username 1-50 chars). Database error -> redirect `?error=server`. |
| 54-58 | Verify the password against the real or fake hash. Wrong or unknown -> `?error=invalid` (same message for both). |
| 60-65 | Throw away any old session, start a new one (prevents *session fixation*), store the user id. |
| 66 | Redirect to the dashboard. |

## `web/LogoutServlet.java` (`/logout`)

| Lines | What it does |
|---|---|
| 14-22 | GET and POST both log out. |
| 25-33 | If there is a session: close the user's live notification sockets, invalidate the session. |
| 33 | Redirect to `login.html`. |

## `web/RegisterServlet.java` (`/register`)

| Lines | What it does |
|---|---|
| 28-30 | Min password length 8. Simple email pattern. |
| 38-44 | Read the form. Email is lower-cased, role upper-cased. |
| 46-65 | Validate: names present, lengths, email shape, password length, passwords match. Each failure redirects back with a message (`fail`). |
| 67-71 | Role must exist **and** be `selfRegistrable`, so nobody can register as ADMIN. |
| 73-81 | Username and email must be unused, **including soft-deleted accounts**. |
| 83-89 | Save the user with a hashed password. Tell admins "new student/teacher registered". |
| 90-94 | A database clash (two people at once) -> friendly error. |
| 95 | Redirect to `login.html?registered=1`. |
| 98-104 | `trim` and `fail` helpers. |

## `web/TokenServlet.java`: tokens for API clients

| Lines | What it does |
|---|---|
| 30 | Handles `/api/token`, `/api/token/refresh`, `/api/token/revoke`. |
| 34, 37 | Refresh tokens last 7 days. Fake hash again for timing safety. |
| 43-58 | Pick the action from the URL. Any unexpected error -> JSON 500. |
| 60-74 | `login`: check username and password, then return an access token and a new refresh token. |
| 76-87 | `refresh`: the refresh token must be valid and its user still active. It is **rotated**: the old one dies, a new one is issued. |
| 89-92 | `revoke`: sign this client out. |
| 94-100 | `pair`: builds the JSON (access token, 15 min, refresh token, 7 days). |
| 106-117 | JSON helpers. `no-store` so tokens are never cached. |

## `web/MeServlet.java`: `GET /api/me`

| Lines | What it does |
|---|---|
| 28-31 | JSON response, no caching. |
| 35-44 | Get the current user. None -> end a stale session and answer 401. |
| 46-51 | Build JSON: first name, last name, username, role. |
| 52-56 | **Admins only:** add counts of students, teachers, admins. |
| 59-63 | Error -> 500. |
| 66-75 | `countByRole`: a count query for one role. |
| 78-96 | A private copy of `Json.quote`. (Duplicate: could use `Json` after the move.) |

## `security/PasswordHasher.java`

| Lines | What it does |
|---|---|
| 16-20 | PBKDF2 with SHA-256, 120,000 rounds, 16-byte random salt, 256-bit result. |
| 25-31 | `hash`: new random salt -> hash -> store `pbkdf2$rounds$salt$hash` (text). |
| 33-47 | `verify`: split the stored text, re-hash the typed password with the same salt and rounds, compare in constant time. Bad format -> `false`. |
| 49-56 | The actual PBKDF2 call. |

## `security/JwtService.java`: signed access tokens

| Lines | What it does |
|---|---|
| 34 | Access tokens last 15 minutes. |
| 41-44 | The fixed header, and patterns to read `sub` (user id) and `exp` (expiry). |
| 46 | Secret loaded once at startup. |
| 52-62 | `issue`: payload = user id + issued time + expiry; signature = HMAC-SHA256 over `header.payload`. Token = `header.payload.signature`. **No role inside**; the role is read from the database each request. |
| 68-96 | `verify`: reject null, over-long, wrong part count, or any header except the exact HS256 one (blocks `alg: none` tricks). Compare signatures in constant time. Read the payload, check expiry, return the user id. Any bad input -> empty. |
| 98-106 | HMAC helper. |
| 108-122 | `loadSecret`: use `LMS_JWT_SECRET` (32+ characters). Otherwise log a warning and use a random secret (tokens die on restart). |

## `models/RefreshToken.java` and `repositories/RefreshTokenRepository.java`

| Where | What it does |
|---|---|
| Entity 21-22 | Stores only the **SHA-256 hash** of the token, so a leaked table cannot sign anyone in. |
| Entity 24-26, 28-33, 35-36 | The owner user, expiry time, `revoked` flag and revoke time. |
| Entity 68-75 | `isExpired`; `isActive` = not revoked, not expired, not deleted. |
| Entity 77-82 | `revoke()` marks it used. |
| Repo 28-34 | `issue`: 32 random bytes -> text (this is the raw token) -> save only its hash -> return the raw token once. |
| Repo 37-42 | `findActive`: hash the given token and look it up. |
| Repo 49-60 | `rotate`: validate, revoke, issue a new one. The revoke is a conditional database update, so the same token cannot be exchanged twice at once. |
| Repo 63-66 | `revoke` (one device). |
| Repo 69-76 | `revokeAllForUser` (all devices, e.g. after a password change). |
| Repo 79-90 | `softDeleteExpired`: cleanup. |
| Repo 101-112 | `hash`: SHA-256 as hex. |

---

# 4. users: accounts and roles

## `models/User.java`

| Lines | What it does |
|---|---|
| 9-10 | Table `users`. |
| 13-17 | First and last name (max 100). |
| 19-20 | Username: unique, max 50. |
| 22-24 | Email: unique, stored lower-case. |
| 26-28 | `password`: holds a **hash**, never the real password. |
| 30-32 | Each user has exactly one `role`. |
| 35-45 | Empty constructor (JPA needs it) and the full constructor. |
| 47-93 | Getters and setters. |
| 95-98 | `toString` deliberately leaves the password out. |

## `models/Role.java`

| Lines | What it does |
|---|---|
| 11-12 | Table `roles`. |
| 16-17 | `name`: unique, upper-case (`TEACHER`). |
| 19-20 | `description`. |
| 26-27 | `selfRegistrable`: may people pick this role on the sign-up form? `false` for ADMIN. |
| 33-61 | Constructor, getters, setters. |

## `models/UserType.java`: the three built-in roles

| Lines | What it does |
|---|---|
| 9-11 | `ADMIN` (not self-registrable), `TEACHER` and `STUDENT` (self-registrable), each with a description. |
| 13-28 | Stores and exposes those two values. |

## `repositories/UserRepository.java`

| Lines | What it does |
|---|---|
| 15-17 | `findByUsername` (active only). |
| 20-27 | `findActiveByRoleNames("TEACHER","ADMIN")`: active users with any of those roles, sorted by name. |
| 30-32 | `findByEmail`. |
| 35-37, 43-45 | `...IncludingDeleted` versions: a deleted account still owns its email and username. |

## `repositories/RoleRepository.java`

`findByName` (active) and `findByNameIncludingDeleted` (use to check a name is really free).

## `RoleSeeder.java`: runs when the app starts

| Lines | What it does |
|---|---|
| 15-16 | `@WebListener`: Tomcat calls it on start and stop. |
| 19-26 | For each role in `UserType`: if no row with that name exists (even deleted), create it. A soft-deleted built-in role is left alone. |
| 29-31 | On stop: close the JPA factory. |

## `web/TeacherServlet.java`: `GET /api/teachers`

| Lines | What it does |
|---|---|
| 28-31 | JSON response, no caching. |
| 32-37 | Not signed in -> 401. |
| 38-42 | Not an admin -> 403. |
| 43-51 | List active teachers and admins as `{id, name, role}`. No emails or passwords. Used by the admin's "owner" picker on the course form. |
| 52-56 | Error -> 500. |

---

# 5. courses: the CRUD feature

## `models/Course.java`

| Lines | What it does |
|---|---|
| 17-18 | Table `courses`. |
| 21-22 | `title`, required, max 200. |
| 28-29 | `description`: unlimited text (`NVARCHAR(MAX)`). |
| 32-33 | `published`: can students see it? |
| 35-37 | `status` (`DRAFT` by default), stored as text. |
| 40-42 | `teacher`: the owner (a `User`), required. |
| 49-51 | `modules`: the list of modules, loaded only when asked (`LAZY`), sorted by position. The foreign key lives on `Module`. |
| 57-65 | `getModules`, `addModule` (keeps both sides in step; save the module afterwards). |
| 67-73 | Constructor. The description goes through `setDescription`, so it is sanitized. |
| 84-86 | `isOwnedBy(user)`: compares teacher id to user id. |
| 101-103 | `setDescription` always runs `HtmlSanitizer.clean`. |
| 117-119 | `setStatus`: null becomes `DRAFT`. |

## `models/CourseStatus.java`

`DRAFT` (being written), `ACTIVE` (running), `ARCHIVED` (retired). Separate from `published`: status is the life stage, published is visibility.

## `models/Module.java` (a section of a course)

| Lines | What it does |
|---|---|
| 14-15 | Table `modules`. |
| 18-20 | `course`: many modules belong to one course. Holds the `course_id` column. |
| 22-27 | `title` (max 200) and sanitized `description`. |
| 29-31 | `position`: order inside the course, starts at 1. |
| 37-42 | Constructor; description sanitized. |
| 64-67 | `setDescription` sanitizes. |

## `repositories/CourseRepository.java`

| Lines | What it does |
|---|---|
| 14-16 | `findPublished`. |
| 18-20 | `findByStatus`. |
| 23-29 | `findVisibleTo(userId)`: active courses that are published **or** owned by this user. This is what teachers and students list. |

## `repositories/ModuleRepository.java`

| Lines | What it does |
|---|---|
| 13-19 | `findByCourse`: a course's active modules, ordered by position then id. |
| 22-29 | `nextPosition`: highest position + 1 (or 1 if none). |

## `web/CourseServlet.java`: `/api/courses`

| Lines | What it does |
|---|---|
| 39 | Handles `/api/courses`. |
| 43-45 | Limits: title 200, description 100,000, list excerpt 160 characters. |
| 47-48 | The two repositories it uses. |
| **GET** 53-81 | Needs sign-in (else 401). With `?id=` -> one course with the full description (404 if you may not see it). Without -> admins get all, others get `findVisibleTo`. Builds a JSON array by hand. |
| **POST** 86-177 | One method creates **and** updates. |
| 87 | Read the form as UTF-8. |
| 89-97 | Must be signed in, be a teacher/admin, and send the AJAX header. |
| 100-116 | No `id` -> new course, owned by the caller. With `id` -> load it (404 if hidden) and check `canEdit` (403). Permission is checked **before** validation. |
| 118-121 | Read title, description, published, status. |
| 123-142 | Validate: title required and not too long, description not too long, status known, an **archived course cannot be published**. |
| 144-145 | Remember the previous owner and whether it was already published (for notifications). |
| 147-164 | Changing the owner (`teacherId`): admins only, and the new owner must be an active teacher or admin. A non-admin may only send their own current owner. |
| 166-171 | Apply the values, save, send notifications. |
| 173 | Reply `201` (created) or `200` with the course. |
| **DELETE** 182-207 | Signed in, AJAX header, course visible, `canEdit`, then **soft delete**. Replies `{"deleted":true}`. |
| 212-225 | `notifyAboutChanges`: tell a new owner "course assigned to you" (unless they did it themselves). Tell admins "course published" the first time it becomes published. Never throws. |
| 228-232 | `find`: course exists, not deleted, caller may view it; else `null` (so the caller gets 404, never revealing it exists). |
| 238-259 | `toJson`: id, title, published, status, teacher, `canEdit` (for the UI to show buttons), updated time. List view gets a short plain-text excerpt; single view gets the full HTML. |
| 261-300 | Helpers: `parseId`, `parseStatus` (blank = DRAFT, unknown = `null`), `trim`, `json`, `error`, `serverError`. |

## `web/ModuleServlet.java`: `/api/modules`

A module follows its course's rules.

| Lines | What it does |
|---|---|
| 38 | Max position 10,000. |
| **GET** 47-79 | `?id=` -> one module. `?courseId=` -> that course's modules in order. 404 if the course is not visible. |
| **POST** 84-159 | Create or update. |
| 98-117 | Create: find the course (`courseId`). Update: find the module, take its course. |
| 118-121 | Only the course owner or an admin may change modules (403). |
| 123-136 | Validate title and description length. |
| 138-149 | Position: blank = last on create, unchanged on update; otherwise must be 1-10,000. |
| 151-155 | Apply, save, reply 201/200. A module **cannot be moved to another course**. |
| **DELETE** 164-189 | Same checks, then soft delete. |
| 194-198 | `findCourse`: visible course or `null`. |
| 201-209 | `findModule`: module must be active, its course not deleted, and visible. |
| 211-220 | `toJson` including `canEdit`. |
| 222-258 | Helpers. |

---

# 6. notifications

## `models/Notification.java` and `NotificationType.java`

| Lines | What it does |
|---|---|
| Entity 17-18 | Table `notifications`. |
| 21-23 | Max lengths: title 200, message 1000, link 255. |
| 25-27 | `recipient`: the user it is for. |
| 29-31 | `type`: `INFO`, `COURSE`, `USER`, `SYSTEM` (the UI picks an icon from it). |
| 33-41 | `title`, `message` (plain text), optional `link` (relative page). |
| 43-48 | `seen` (column `is_read`, because READ is awkward in SQL) and `readAt`. |
| 12-15 (doc) | Soft delete here means **dismissed**. |

## `repositories/NotificationRepository.java`

Every change method takes the **acting user's id**, so one user can never touch another user's notifications by guessing an id.

| Lines | What it does |
|---|---|
| 18-25 | `findRecent`: newest first, limited. |
| 27-33 | `countUnread`. |
| 36-44 | `markRead(id, userId)`: one update with `WHERE id = ? AND recipient = ?`. True only if exactly one row changed. |
| 47-54 | `markAllRead`. |
| 57-65 | `dismiss`: sets `deleted = true`. |

## `web/NotificationService.java`: the one place to call to notify someone

| Lines | What it does |
|---|---|
| 24 | Link whitelist: relative in-app paths only, no `http://`, no `//host`. |
| 38-47 | `notifyUser`: user must exist; cut the text to fit; drop bad links; save; push live via the hub. |
| 50-56 | `notifyUserQuietly`: same, but only logs errors. A failed notification must not break the action that caused it. |
| 59-69 | `notifyAdminsQuietly`: every active admin except the person who did it. |
| 72-74 | `pushUnread`: tell the user's open tabs the unread count changed. |
| 78-91 | `toJson` and `pushJson`. |
| 95-103 | `safeLink`, `cut`. |

## `web/NotificationHub.java`: who is connected right now (in memory)

| Lines | What it does |
|---|---|
| 28 | One shared `INSTANCE`. |
| 30-32 | Tickets last 30 s. Max 5 connections per user. Max 10,000 waiting tickets. |
| 44-46 | `sessions`: user id -> their open sockets. `tickets`: ticket -> user. |
| 54-69 | `issueTicket`: purge expired tickets, refuse if too many, make a random one-time ticket. |
| 72-75 | `consumeTicket`: remove it (works once), return the user id if not expired. |
| 79-88 | `register`: add a socket; if more than 5, close the oldest. |
| 90-95 | `unregister`. |
| 97-100 | `connectionCount`. |
| 103-116 | `sendToUser`: send to each socket, drop the dead ones. |
| 119-126 | `disconnectUser`: close all (used on sign-out). |
| 129-142 | `send`: one message, under a lock so writes never overlap. |
| 144-152 | `close`: close quietly. |

**Why tickets?** A plain WebSocket cannot send your login header and cookies can be abused by other sites. So the page first POSTs to `negotiate` (proving who it is) and gets a 30-second, single-use ticket. The socket URL carries that ticket.

## `web/NotificationSocket.java`: `ws://.../ws/notifications?ticket=...`

| Lines | What it does |
|---|---|
| 33 | WebSocket endpoint. |
| 39 | Idle connections close after 10 minutes. |
| 40-41 | Patterns to read `action` and `id` from a tiny JSON message. |
| 45-57 | `onOpen`: spend the ticket. None or bad -> close. Otherwise remember the user, register the socket, send `{"type":"ready","unread":n}`. |
| 59-92 | `onMessage` (max 1 KB): ignore unauthenticated sockets. `ping` -> `pong`. `markRead` -> mark and update every tab. `markAllRead` -> same. Unknown actions are ignored. |
| 94-103 | `onClose` / `onError`: forget the socket. |

## `web/NotificationServlet.java`: HTTP version (also the fallback)

| Lines | What it does |
|---|---|
| 27 | `/api/notifications` and `/api/notifications/negotiate`. |
| 38-56 | GET: unread count plus the newest `limit` (1-100, default 20). |
| 59-101 | POST: sign-in + AJAX header required. `negotiate` -> one-time ticket. `action=readAll` or `action=read&id=` -> mark read, then push the new count to the user's other tabs. |
| 104-125 | DELETE `?id=` -> dismiss. |
| 127-159 | Helpers (`parseLimit`, `parseId`, JSON, errors). |

---

# 7. audit: the trail of who did what

## `models/AuditLog.java`

Append-only: no setters, every column `updatable = false`.

| Lines | What it does |
|---|---|
| 16-18 | Table `audit_logs`. |
| 20-26 | Maximum length of each column. |
| 28-66 | Fields: user id (null if anonymous), username snapshot, role, method, path, query string, resource id, status code, duration, IP, user agent. The user is stored as a plain id and name (not a foreign key), so the trail still reads fine after the user is renamed or removed. |
| 72-86 | Constructor cuts every value to fit its column, so a long header can never lose the log line. |
| 89-91 | `cut` helper. |
| 137-141 | `toString`. |

## `repositories/AuditLogRepository.java`

| Lines | What it does |
|---|---|
| 17-23 | `findRecent(page, size)`, newest first. |
| 26-32 | `findRecentByUser`. |
| 34-42 | `softDelete` and `restore` **throw**: logs cannot be deleted or changed. |

## `web/AuditFilter.java`: writes one log row per request

Declared in `web.xml` (not `@WebFilter`) so it is the **outermost** filter and also sees requests that `ApiAuthFilter` rejects. Covers `/api/*`, `/login`, `/register`, `/logout`.

| Lines | What it does |
|---|---|
| 48-53 | Queue size 1000, flush 10 s. Parameter names containing `pass`, `token`, `secret`, `key`, `auth`, `credential` get their value hidden. `GET/HEAD/OPTIONS/TRACE` are "safe" methods. |
| 62-72 | `init`: read `logReads`. Create **one background thread** with a queue. If the queue is full, the request thread writes the row itself, so nothing is lost. |
| 75-103 | `doFilter`: skip plain reads unless `logReads`. Find the user **before** the chain (sign-out destroys the session inside it). Time the request. In `finally`, record it (status 500 if it threw). |
| 106-120 | `destroy`: stop accepting rows, wait up to 10 s to write the rest. |
| 125-150 | `record`: collect everything on the request thread: user (if nobody was resolved, the user id from the session and the typed `username` parameter), method, path, redacted query, `id` parameter, status, time, IP (only `getRemoteAddr`; `X-Forwarded-For` can be faked), user agent. Hand the row to the writer. Auditing never breaks the request. |
| 153-160 | `store`: save the row; on any failure log it. |
| 162-169 | `currentUserOrNull`. |
| 172-180 | `sessionUserId`: read the id from the session without a database call. |
| 186-193 | `idParameter`: read **after** the chain, because asking earlier would make the container parse the form before the servlet sets UTF-8. |
| 196-213 | `redact`: `a=1&password=x` -> `a=1&password=***`. |
| 215-223 | `isSecret`. |

---

# 8. config: template leftovers

| File | What it is |
|---|---|
| `JakartaRestConfiguration.java` | NetBeans template: turns on JAX-RS at `/resources`. |
| `resources/JakartaEE8Resource.java` | NetBeans template: `GET /resources/rest` answers `ping`. |

Tomcat has no JAX-RS, so these do nothing here. Safe to delete later.

---

# 9. Where things are configured

| File | What it does |
|---|---|
| `pom.xml` | Maven build: WAR, Java 8, dependencies (SQL Server driver, EclipseLink, jsoup, Jakarta API). |
| `WEB-INF/web.xml` | Registers `AuditFilter` and its URLs, sets session timeout (30 min). |
| `WEB-INF/beans.xml` | CDI marker (`bean-discovery-mode="all"`). The app does not use CDI. |
| `META-INF/context.xml` | Tomcat context file: the app lives at `/lms_redukasyon`. |
| `db/setup-sql-login.sql` | Optional script. Creates the `lms_app` SQL login, lets it create the database, and gives it owner rights inside it. Run once as admin and replace the placeholder password first. |
