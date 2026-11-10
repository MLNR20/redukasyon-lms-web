# LMS Redukasyon: code base guide

This folder explains the project as it stands today. Read the files in order; each one is short.

| File | What it covers |
|------|----------------|
| `README.md` (this file) | What the app is, how it is laid out, how a request flows |
| [`01-data-model.md`](01-data-model.md) | Database tables (entities), relationships, soft delete |
| [`02-backend.md`](02-backend.md) | Repositories, servlets, authentication, JWT, notifications hub |
| [`03-api-reference.md`](03-api-reference.md) | Every HTTP / WebSocket endpoint with its rules |
| [`04-frontend.md`](04-frontend.md) | Pages and the reusable JavaScript components |
| [`05-security.md`](05-security.md) | What protects what, and what is still missing |
| [`06-running-and-testing.md`](06-running-and-testing.md) | Setup, configuration, how it was verified, known gaps |
| [`07-feature-map.md`](07-feature-map.md) | Planned grouping of the Java code by feature (auth, users, courses, ...) |
| [`08-line-by-line.md`](08-line-by-line.md) | Simple line-by-line explanation of the Java backend |
| [`09-frontend-line-by-line.md`](09-frontend-line-by-line.md) | Simple line-by-line explanation of the pages and components |

## What it is

A learning management system (LMS) for teachers and students:

* people **register** (as student or teacher) and **sign in**;
* **teachers** create **courses** made of **modules**, with rich-text descriptions;
* **admins** see everything, can hand a course to another teacher, and get notified about sign-ups and published courses;
* everyone gets **live notifications** (a bell in the page header) over a WebSocket.

## Technology

| Layer | Choice |
|-------|--------|
| Packaging / server | Maven WAR, targeting **Tomcat 9** (servlets `javax.*`, Java 8 source level) |
| Database | **Microsoft SQL Server**, accessed with JPA (**EclipseLink 3.0.3**, `jakarta.persistence.*`) |
| Web layer | Plain **servlets and filters** (no framework), JSON written by hand |
| Real time | **WebSocket** (`javax.websocket`) with a SignalR-style "hub" |
| HTML cleaning | **jsoup** (`HtmlSanitizer`) |
| Front end | Static HTML pages, **jQuery**, **Tailwind CSS** (CDN), **Flowbite**, **Lucide** icons, **Quill** editor |

> The JAX-RS sample (`JakartaRestConfiguration`, `resources/JakartaEE8Resource`) is the NetBeans template and is not used by the app. Tomcat has no JAX-RS runtime, so everything real is a servlet.

## Folder map

```
lms_redukasyon/
  pom.xml                      Maven build (dependencies: SQL Server driver, EclipseLink, jsoup, Jakarta API)
  downloads/                   these guides (not part of the WAR)
  src/main/java/com/mycompany/lms_redukasyon/
    models/                    JPA entities: User, Role, Course, Module, Notification, RefreshToken, BaseEntity ...
    repositories/              database access; GenericRepository + one small class per entity
    security/                  PasswordHasher (PBKDF2), JwtService (HS256), HtmlSanitizer (jsoup)
    web/                       servlets, filters, the WebSocket endpoint and notification hub
    JPAUtil, DatabaseInitializer   build the EntityManagerFactory; create the database if missing
    RoleSeeder                 creates ADMIN / TEACHER / STUDENT roles at startup
  src/main/resources/META-INF/persistence.xml    JPA settings (connection, entity list, DDL mode)
  src/main/webapp/
    *.html                     the pages
    assets/js/lms-session.js   shared page setup
    assets/js/components/      reusable components (navbar, sidebar, card, datatable, rich text, notifications)
    assets/css/lms.css         fonts + styling for rich-text output
```

## How a request flows

Browser page (HTML + jQuery) -> **filter** -> **servlet** -> **repository** -> database.

1. **Page access.** `AuthFilter` guards the HTML pages: no session means redirect to `login.html`.
2. **API access.** `ApiAuthFilter` guards every `/api/*` URL: it needs the login session *or* a `Bearer` JWT. Only `/api/token...` is public.
3. **Servlet.** Reads the signed-in user (`Auth.currentUser`), checks permissions itself, validates input, calls repositories, writes JSON.
4. **Repository.** `GenericRepository` does the common work (save, find, paging, counts, soft delete). Each entity adds the queries only it needs.
5. **Entity.** Plain JPA classes. They hold data and a few rules (for example a `Course` cleans its own description).

Live updates take a side road: a servlet calls `NotificationService`, which saves a `Notification` and pushes it through `NotificationHub` to the user's open WebSocket connections.

## Who does what (roles)

| Role | Can |
|------|-----|
| `STUDENT` | Register, sign in, see **published** courses and their modules, read their own notifications |
| `TEACHER` | Everything a student can, plus create courses/modules and edit or delete **their own**; sees their own drafts |
| `ADMIN` | See and change everything, reassign a course to another teacher; is notified of sign-ups and published courses |

`ADMIN` cannot be chosen on the public registration form (the role is not "self registrable"). Promote a user in the database or with a script.
