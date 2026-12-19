# 6. Running, testing and known gaps

## Run it

You need: JDK 8+ (the project compiles at Java 8), Maven (NetBeans bundles one), **Tomcat 9** (not 10: the code uses
`javax.*`), and a **SQL Server** instance.

1. Make sure SQL Server accepts connections from Java. With `integratedSecurity=true` the Microsoft JDBC auth DLL must be
   available, and the instance needs **TCP/IP enabled** (SQL Server Configuration Manager).
2. Check the connection in `src/main/resources/META-INF/persistence.xml` (or set `LMS_DB_URL`, `LMS_DB_USER`, `LMS_DB_PASSWORD`).
   The database named in the URL is created on first start if it is missing (the login needs the `dbcreator` role).
   To use a SQL login instead of integrated security, enable TCP/IP and "SQL Server and Windows Authentication mode"
   (restart the service), then run `db/setup-sql-login.sql` after putting your own password in it, and pass the login to
   Tomcat with `-DLMS_DB_USER=lms_app -DLMS_DB_PASSWORD=...` (for example in `bin/setenv.bat`).
3. Set `LMS_JWT_SECRET` to a long random string (see the security guide).
   On this machine it is already set as a **Windows user environment variable** (a random 64-character value, along with
   `LMS_DB_URL` = the URL from `persistence.xml`). Programs only see user variables **after they are restarted**, so close and
   reopen NetBeans (and Tomcat) once. To change or re-create them (PowerShell, then restart NetBeans):

```powershell
[Environment]::SetEnvironmentVariable('LMS_JWT_SECRET', '<new 32+ character random value>', 'User')
[Environment]::SetEnvironmentVariable('LMS_DB_URL', '<jdbc url>', 'User')
# only when using a SQL login (db/setup-sql-login.sql); the password is yours, so set it yourself:
[Environment]::SetEnvironmentVariable('LMS_DB_USER', 'lms_app', 'User')
[Environment]::SetEnvironmentVariable('LMS_DB_PASSWORD', '<your password>', 'User')
```

   Changing `LMS_JWT_SECRET` signs everyone out of the API: existing access tokens stop working.
4. In NetBeans: right-click the project, **Clean and Build**, then **Run** (Tomcat 9). The first start downloads jsoup and creates the tables.
5. Open `register.html`, sign up, then make yourself an admin in SQL:

```sql
UPDATE users SET role_id = (SELECT id FROM roles WHERE name = 'ADMIN') WHERE username = 'your_username';
```

## Image storage (Docker)

Pictures uploaded as course **materials** (content type `IMAGE`) are not kept in the database. They live in a Docker
container running SeaweedFS, an S3-compatible object store; the database row only holds the object's name, type and
size (`module_contents.image_key`, `image_type`, `image_size`). The browser never talks to the container: the app reads
the file and serves it from `GET /api/content-image?id=...`, so the course's visibility rules still apply.

1. Add two values of your own (long and random) to `.env`, as in `.env.example`:
   `LMS_STORAGE_ACCESS_KEY` and `LMS_STORAGE_SECRET_KEY`.
2. Start the container (needs Docker Desktop running): `docker compose up -d image-storage`.
   It listens on `127.0.0.1:8333` only and keeps files in the named volume `lms_images`, which survives restarts
   and `docker compose down` (`docker compose down -v` deletes the images).
3. Start Tomcat with the **same two values** as environment variables (or `-D` properties), like the database ones.
   Optional: `LMS_STORAGE_ENDPOINT` (default `http://127.0.0.1:8333`) and `LMS_STORAGE_BUCKET` (default `lms-images`,
   created on the first upload).

Without the two keys, uploading an image is refused with a clear message and everything else keeps working. If the
container is stopped, uploads and image views answer 502 and nothing half-saved is left behind. Limits: PNG, JPEG, GIF or
WebP only (checked from the file's first bytes, SVG refused), 5 MB. Replacing an image, or changing the item to another
type, removes the old file from the container; a soft-deleted item keeps its file so it can be restored.
The storage code speaks the S3 protocol, so MinIO, AWS S3 or Cloudflare R2 work by changing the endpoint and keys.

## What was checked, and how

Everything below was run during development on a developer machine **without** SQL Server, Tomcat 9 or the real jsoup,
so those three are the remaining unknowns.

| Check | Method | Result |
|-------|--------|--------|
| Whole project compiles | `javac --release 8` against the Jakarta 8 API | passes |
| Data layer: roles, users, unique email, courses, modules, one-to-many, soft delete, counts, refresh tokens | real EclipseLink against in-memory **H2** | all passed |
| Servlets with real permission code: course/module ownership, student/teacher/admin rules, CSRF header, reassignment, deleted courses | the real servlets driven with fake requests, on H2 | 44 checks passed |
| JWT: round trip, tampering, `alg: none`, wrong algorithm, expiry, garbage, soft-deleted user, refresh rotation, revoke | unit-style checks + real filter/servlet on H2 | 40+ checks passed |
| Notifications end to end: tickets, WebSocket push to several tabs, offline delivery, read/dismiss sync, other users blocked, connection limits, oversized messages | the whole app on **embedded Tomcat 10.1** (a copy of the source with `javax.*` renamed to `jakarta.*`), real HTTP and WebSocket clients | all passed |
| Browser: login, dashboard bell goes live, toast on push, data table search/sort/paging/actions, student vs admin views | real app on embedded Tomcat + the browser pane | worked as designed |

Not verified: SQL Server itself (the `NVARCHAR(MAX)` columns, identity retrieval, `create-or-extend` against real tables),
Tomcat 9's WebSocket and filter behavior, real jsoup output, real browsers other than the one used, load or many users.

**The test programs are not in the repository.** They were throw-away files outside the project. Turning them into
`src/test` (JUnit + an H2 test persistence unit) is a good next step.

## Known gaps and loose ends

* The sidebar entry **Recycle bin** is still a placeholder (`href="#"`); there is no enrollment model, so students
  cannot join a course yet (and so no per-course student list).
* **Roles, permissions, progression and awards** (added later) are checked in the code and on an in-memory H2
  database, and driven in a browser against H2, but **not yet run against SQL Server**. On first start against an
  existing database EclipseLink adds the `roles.system_role` column (declared `BIT NOT NULL DEFAULT 0` so existing
  rows are accepted) and creates `permissions`, `role_permissions`, `awards`, `user_awards` and `course_covers`.
  Check that the first start on SQL Server logs no DDL errors.
* Defaults worth knowing: a new `permissions` row is granted to its default roles **only the first time it is
  created**, so changes made on the Roles page survive restarts. TEACHER starts with just `COURSE_CREATE`; seeing
  every student's progress (`PROGRESS_VIEW_ALL`) and granting awards (`AWARD_GRANT`) are admin-only until an admin
  gives them to a role that is not available at registration.
* Course cover images are stored in the database (`course_covers`, up to 2 MB, PNG/JPEG/GIF/WebP). A large number
  of big covers will grow the database; move them to files or object storage if that matters.
* The notification bell appears on the dashboard, courses and notifications pages only; add
  `<div data-lms-notifications class="relative"></div>` and the script to other pages as needed.
* `DatabaseTest.java` is a manual smoke test sitting in `src/main`; it belongs in `src/test`.
* `pom.xml` still contains a block of `<property name=...>` lines inside `<properties>` left from the template (harmless, unused).
* `JakartaRestConfiguration` / `resources/JakartaEE8Resource` are template leftovers and can be deleted.
* No scheduled cleanup yet: `RefreshTokenRepository.softDeleteExpired()` exists but nothing calls it; old notifications are never purged.
* Signing in on the login page does not use refresh tokens; they are only for API clients (`/api/token`).

## Where to extend

| I want to ... | Do this |
|---------------|---------|
| Add a table | Entity in `models/` extending `BaseEntity`, list it in `persistence.xml`, repository extending `GenericRepository` |
| Add an API | Servlet in `web/` under `/api/...` (the filter protects it), use `Auth.currentUser` and check permissions |
| Tell a user something | `NotificationService.notifyUser(userId, type, title, message, link)` |
| Add a list screen | `$('#x').lmsDataTable({...})`, see `notifications.html` |
| Add a page behind sign-in | Add it to `AuthFilter`, call `LMS.init()` |
