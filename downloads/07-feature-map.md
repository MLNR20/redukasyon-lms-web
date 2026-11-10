# Feature map: which code belongs to which feature

Today the Java code is grouped by **type of file** (`models/`, `repositories/`, `web/`). To find everything about "login" you have to look in four folders. The plan is to group by **feature** instead, so one folder holds everything for one job.

> **Status: planned, not applied yet.** Another session ("Quiz module") is still adding files to this project, so no Java file has been moved. The table below says where each file will go. Quiz and module-content files are not listed because they are still being written.

Base package: `com.mycompany.lms_redukasyon`

## Target layout

```
com.mycompany.lms_redukasyon
  auth/           sign in, sign out, register, tokens, "who is the current user"
  users/          user accounts, roles, role seeding, teacher list
  courses/        the CRUD feature: courses and their modules
  notifications/  stored notifications + live WebSocket delivery
  audit/          the audit trail (who did what)
  common/         building blocks used by several features
  database/       how the app connects to SQL Server
  config/         NetBeans template leftovers (unused JAX-RS sample)
```

## Where each file goes

| Feature | Files (current location -> new name) |
|---|---|
| **auth** | `web/Auth`, `web/ApiAuthFilter`, `web/AuthFilter`, `web/LoginServlet`, `web/LogoutServlet`, `web/RegisterServlet`, `web/TokenServlet`, `web/MeServlet`, `security/JwtService`, `security/PasswordHasher`, `models/RefreshToken`, `repositories/RefreshTokenRepository` |
| **users** | `models/User`, `models/Role`, `models/UserType`, `repositories/UserRepository`, `repositories/RoleRepository`, `RoleSeeder`, `web/TeacherServlet` |
| **courses** | `models/Course`, `models/CourseStatus`, `models/Module`, `repositories/CourseRepository`, `repositories/ModuleRepository`, `web/CourseServlet`, `web/ModuleServlet` (quiz and module-content files join here, or get their own `quizzes/` folder, once that session is done) |
| **notifications** | `models/Notification`, `models/NotificationType`, `repositories/NotificationRepository`, `web/NotificationServlet`, `web/NotificationService`, `web/NotificationHub`, `web/NotificationSocket` |
| **audit** | `models/AuditLog`, `repositories/AuditLogRepository`, `web/AuditFilter` |
| **common** | `models/BaseEntity`, `repositories/GenericRepository`, `web/Json`, `security/HtmlSanitizer`, `util/CancellationToken`, `util/CancellationTokenSource`, `util/OperationCancelledException` |
| **database** | `JPAUtil`, `DatabaseInitializer`, `DatabaseTest` |
| **config** | `JakartaRestConfiguration`, `resources/JakartaEE8Resource` |

## What has to change when the files move

1. **`package` and `import` lines** in every moved file.
2. **Visibility.** `Auth`, `Json`, `NotificationService` and `NotificationHub` are package-private today because everything lived in `web`. Once features are separate packages, the pieces other features call must become `public`.
3. **`persistence.xml`** lists each entity by full class name, so every `<class>` line changes.
4. **`web.xml`** names `AuditFilter` by full class name, so that line changes.
5. **Nothing changes for the browser.** URLs such as `/api/courses`, `/login` and `/ws/notifications` come from annotations, not from folders.

## Front end: left as it is

The pages stay flat in `src/main/webapp/`. Two reasons:

* `Notification.link` values like `course.html?id=3` are saved in the database. Moving `course.html` would break links that already exist.
* The pages call the API with relative paths (`api/courses`). A page inside a sub-folder would need every one rewritten.

Logical grouping of the front end:

| Feature | Pages / scripts |
|---|---|
| auth | `login.html`, `register.html`, `assets/js/lms-session.js` |
| courses | `courses.html`, `course.html`, `course-form.html`, `module-form.html`, `assets/js/components/lms-rich-text.js` |
| notifications | `notifications.html`, `assets/js/components/lms-notifications.js`, `assets/js/components/lms-datatable.js` |
| dashboard | `dashboard.html`, `assets/js/components/lms-card.js` |
| shared layout | `index.html`, `assets/js/components/lms-navbar.js`, `lms-sidebar.js`, `lms-footer.js`, `assets/css/lms.css` |

The line-by-line explanations are in [`08-line-by-line.md`](08-line-by-line.md) (backend) and [`09-frontend-line-by-line.md`](09-frontend-line-by-line.md) (front end).
