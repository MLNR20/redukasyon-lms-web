# 1. Data model

All entities live in `src/main/java/com/mycompany/lms_redukasyon/models/` and are listed in `persistence.xml`
(`exclude-unlisted-classes` is on, so **a new entity must be added there**).

## Tables

Every table also has the columns from `BaseEntity` (see below).

| Entity -> table | Columns (besides the base ones) | Notes |
|-----------------|--------------------------------|-------|
| `Role` -> `roles` | `name` (unique), `description`, `self_registrable` | Seeded at startup from `UserType`: ADMIN, TEACHER, STUDENT. ADMIN is not self-registrable. |
| `User` -> `users` | `first_name`, `last_name`, `username` (unique), `email` (unique, stored lower-case), `password`, `role_id` | `password` holds a **PBKDF2 hash**, never the real password. |
| `RefreshToken` -> `refresh_tokens` | `token_hash` (unique), `user_id`, `expires_at`, `revoked`, `revoked_at` | Only a SHA-256 hash of the token is stored. |
| `Course` -> `courses` | `title`, `description` (`NVARCHAR(MAX)`), `is_published`, `status`, `teacher_id` | `status` is `DRAFT`, `ACTIVE` or `ARCHIVED`. `teacher_id` is the owner. |
| `Module` -> `modules` | `course_id`, `title`, `description` (`NVARCHAR(MAX)`), `position` | A section of a course; `position` orders them. |
| `Notification` -> `notifications` | `user_id`, `type`, `title`, `message`, `link`, `is_read`, `read_at` | `type` is `INFO`, `COURSE`, `USER` or `SYSTEM`. Plain text only. |

### Relationships

```
Role 1 ---- * User 1 ---- * Course 1 ---- * Module
                |   \
                |    `---- * Notification      (recipient)
                `-------- * RefreshToken
```

* A user has exactly one role. A course belongs to one teacher (user). A module belongs to one course.
* `Course.modules` is the "one" side (`@OneToMany(mappedBy = "course")`); the foreign key lives on `Module`.
  That collection also contains soft-deleted modules, so read with `ModuleRepository.findByCourse(courseId)` instead.

## `BaseEntity`: the columns every table has

| Column | Meaning |
|--------|---------|
| `id` | Auto number (SQL Server `IDENTITY`) |
| `date_created`, `date_updated` | Filled in automatically on insert / update |
| `deleted`, `date_deleted` | **Soft delete** flag and when it happened |

## Soft delete

Nothing is ever removed from the database; "delete" sets `deleted = true`.

* `GenericRepository` hides deleted rows from every normal read (`findById`, `findAll`, `findAllBy`, `findOneBy`, counts).
* Look at them with `findByIdIncludingDeleted`, `findOneByIncludingDeleted`, `findAllDeleted` (the "recycle bin").
* `softDelete(id)` returns `true` if a row was flagged, `false` if it was missing or already deleted.
  `restore(id)` brings it back.
* Totals: `countActive()` (same as `count()`), `countActiveBy(attribute, value)`, `countDeleted()`, `countAll()`.
* Consequences to remember:
  * A deleted user still **owns** their username and email (the unique constraints cover all rows), so nobody can re-use them.
  * A deleted course hides its modules (the servlets check the course first).
  * A deleted notification means "dismissed".

## Rich-text fields

`Course.description` and `Module.description` are HTML from the editor. Their **setters run the HTML through
`HtmlSanitizer`** (allow-list: paragraphs, headings 1-3, bold/italic/underline/strike, lists, quotes, code, links),
so the stored value is safe to show without escaping. An empty editor (`<p><br></p>`) is stored as `null`.

## How the database is created

`persistence.xml` sets `eclipselink.ddl-generation = create-or-extend-tables`: missing tables and columns are created
at startup, nothing is dropped. `DatabaseInitializer` creates the SQL Server database itself if the name in the JDBC URL
does not exist. Adding a **required (NOT NULL) column to a table that already has rows** will fail; add a default or
clean the table first.

`<shared-cache-mode>NONE</shared-cache-mode>` turns off EclipseLink's second-level cache. With it on, a cached `Course`
kept a stale, empty `modules` list. Fine at this scale.
