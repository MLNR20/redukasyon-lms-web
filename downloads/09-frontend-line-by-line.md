# Front end, line by line (simple version)

Paths are under `src/main/webapp/`. The course pages are still being changed by the "Quiz module" session (it is adding content and quiz links to `course.html`), so those are explained **by function**, not by line number. The other files are explained by line range.

## How every signed-in page works

1. The page loads Tailwind (styling), Flowbite (menus), jQuery, Lucide (icons) from CDNs.
2. It loads the small components in `assets/js/components/`.
3. `LMS.init()` (from `lms-session.js`) calls `api/me`. Not signed in -> 401 -> the browser goes to `login.html`.
4. The page calls its own API (`api/courses`, ...) with jQuery `$.ajax`. jQuery adds `X-Requested-With: XMLHttpRequest` automatically, which the server requires for changes.
5. Server text is put on the page with `.text()` (never as HTML), so a title like `<script>` shows as plain text.

---

# auth pages

## `login.html` (92 lines)

| Lines | What it does |
|---|---|
| 1-19 | Page head: title, fonts, `lms.css`, Tailwind, Flowbite, navbar and footer components (`defer` = load after the page is parsed). |
| 20-21 | `<body>` and a navbar with Home / Login / Register links. |
| 28 | The form. `action="login" method="post"` sends a normal form post to `LoginServlet`. `novalidate` turns off the browser's own popups so our message shows. |
| 29-40 | Username (max 50) and password inputs. |
| 42 | Green "Account created" message, hidden until needed. |
| 43 | Red error message, hidden until needed. |
| 45-48 | Submit button. |
| 50-53 | Link to `register.html`. |
| 58 | Footer component. |
| 62-77 | Reads the URL. `?registered=1` shows the green message. `?error=invalid` or `?error=server` shows the matching red text. Unknown codes fall back to "invalid". `textContent` is used, so it is never parsed as HTML. |
| 79-89 | On submit: if username or password is empty, stop the post (`preventDefault`) and show a message. Otherwise hide the error and let it post. |

## `register.html` (134 lines)

| Lines | What it does |
|---|---|
| 28 | Form posting to `register`. |
| 29-40 | First and last name side by side. |
| 42-52 | Username and email. |
| 54-61 | "I am a" dropdown: Student or Teacher only. (The server also refuses ADMIN.) |
| 63-75 | Password and confirm password, at least 8 characters. |
| 77 | Red error line. |
| 94 | Loads jQuery. |
| 100-102 | `showError`: `.text()` then un-hide. |
| 105-108 | `RegisterServlet` redirects back with `?error=message`. Show it. |
| 110-130 | On submit, check in the browser: names present, email shape, password length 8+, passwords match. Problem -> stop and show it. The server repeats every check. |

## `assets/js/lms-session.js` (65 lines): shared setup for signed-in pages

| Lines | What it does |
|---|---|
| 15 | Creates the global `LMS` object. |
| 18-27 | The sidebar menu: Dashboard, Courses, Notifications for everyone. Progress and Awards for everyone; Users, Roles & permissions and Audit logs only for people whose role holds the matching permission (`permissions` list; `roles` still works), Recycle bin for admins (`#` = not built yet). |
| 29-45 | `init()`: calls `api/me`. Success -> writes the name and role into the navbar and gives the sidebar its menu and role. Failure with 401 -> go to `login.html`. Returns a promise so pages can continue. |
| 47-53 | `isAdmin`, `canManage` (admin or teacher). These only decide what to **show**. The server decides what is **allowed**. |
| 55-57 | `param('id')`: read a value from the URL. |
| 60-62 | `errorMessage`: the server's `{"error": "..."}` text, or a default. |
| 64 | What is exposed. |

---

# dashboard

## `dashboard.html` (99 lines)

| Lines | What it does |
|---|---|
| 23-25 | Navbar, filled in later from `api/me`. |
| 29-39 | Sidebar with its menu written out. Role-limited items are hidden by role. |
| 44-45 | Heading and a welcome line. |
| 48 | Notification bell placeholder. |
| 52-57 | Four stat cards: courses, students, teachers, admins. They show `-` until data arrives. |
| 59-62 | "Recent activity" box (empty for now). |
| 73-95 | On load: call `api/me`. Fill the navbar and sidebar, write "Welcome back, Name". If the reply has `stats` (admins only), push each number into its card. A 401 goes to the login page. |

## `assets/js/components/lms-card.js` (105 lines)

A reusable stat card.

| Lines | What it does |
|---|---|
| 28-35 | Default options and colour classes (blue, green, amber, red, gray). |
| 38-41 | `safeHref`: blocks `javascript:` links. |
| 43-52 | `readData`: reads `data-title`, `data-value`, ... from the element. |
| 54-76 | `build`: makes the card (a link if `href` is set), the title and big value, optional description and icon. Text goes in with `.text()`. |
| 78-82 | Redraw Lucide icons. |
| 84-95 | `$.fn.lmsCard`: `lmsCard({...})` creates a card, `lmsCard('set', {value: 5})` updates one. |
| 98-100 | `$.lmsCard(...)`: make a card not yet on the page. |
| 102-104 | On page load, turn every `data-lms-card` element into a card. |

---

# courses (the CRUD pages)

## `courses.html`: the list

| Part | What it does |
|---|---|
| Head and layout | Same shell as the dashboard: navbar, sidebar, a heading, a "New course" link, a list area. |
| `STATUS_STYLE` | Colour for each status badge. |
| `badge`, `label` | Small helpers to make a rounded badge and to turn `ACTIVE` into `Active`. |
| `card(c)` | Builds one course card: status badge, "Published/Unpublished" (managers only), title link to `course.html?id=...`, teacher, excerpt. If the server says `canEdit`, adds **Edit** and **Delete**. |
| `load()` | `GET api/courses`, empties the list, adds a card per course, updates "N courses". |
| Delete click | Asks to confirm, then `DELETE api/courses?id=...`. Success -> reload. Failure -> show message. |
| `LMS.init()` | Remember who you are, show "New course" only to managers, then `load()`. |

## `course.html`: one course with its modules

| Part | What it does |
|---|---|
| `LMS.param('id')` | Which course. None -> "No course selected." |
| Course load | `GET api/courses?id=` -> title, status badge, "Taught by", description (inserted as HTML; it was sanitized on the server), Edit link if `canEdit`. |
| `loadModules` | `GET api/modules?courseId=` -> one card per module. Shows "+ Add module" only if `canEdit`. |
| `moduleCard` | Position and title, sanitized description, Edit and Delete if allowed. |
| Delete module | Confirm -> `DELETE api/modules?id=` -> reload modules. |
| Quiz session additions | `loadExtras`, `contentItem`, `quizItem`: under each module, loads `api/contents` and `api/quizzes` and lists them. **Work in progress by the other session, so not described further.** |

## `course-form.html`: create or edit a course

| Part | What it does |
|---|---|
| `courseId = LMS.param('id')` | Present -> edit. Missing -> create. |
| `startEditor` | Turns the description textarea into the rich-text editor. |
| `fill(c)` | Puts an existing course into the fields. The description is set **before** the editor starts. |
| Submit handler | Checks a title exists and "archived" is not also "published". `POST api/courses` with id, title, status, published, teacherId, description. Success -> go to `course.html?id=`. 401 -> login. Other error -> show it. |
| `LMS.init()` block | Students are sent back to `courses.html`. Admins get an "owner" dropdown filled from `api/teachers`. Editing -> load the course; if `canEdit` is false, go to the course page; otherwise fill and start the editor. |

## `module-form.html`: create or edit a module

| Part | What it does |
|---|---|
| `moduleId` / `courseId` | `id` = editing a module. `courseId` = adding to that course. Neither -> disable the form. |
| `pointBackTo` | Points "Back" and "Cancel" at the module's course. |
| Submit handler | Needs a title. `POST api/modules` with id, courseId, title, position, description. Success -> back to the course. |
| `LMS.init()` block | Students leave. Creating -> start the editor. Editing -> `GET api/modules?id=`, fill the fields, start the editor. |

## `assets/js/components/lms-rich-text.js` (89 lines): the editor

| Lines | What it does |
|---|---|
| 25-31 | Toolbar buttons: headings, bold/italic/underline/strike, lists, quote, code, link, clear. |
| 33-36 | `toHtml`: Quill's empty value `<p><br></p>` is reported as `''`. |
| 38-47 | `$.fn.lmsRichText`: if Quill is missing, warn. `lmsRichText('html')` returns the current HTML. |
| 49-61 | Create an editor div before the textarea and hide the textarea. |
| 63-67 | Start Quill with the toolbar. |
| 69-73 | If the textarea already has HTML (editing), paste it in. |
| 75-80 | Keep the hidden textarea equal to the editor (on every change and on submit). |
| 86-88 | On page load, upgrade any `textarea[data-lms-rich-text]`. |

The server still cleans the HTML (`HtmlSanitizer`), because a browser can be bypassed.

## `assets/css/lms.css` (26 lines)

| Lines | What it does |
|---|---|
| 1-10 | Raleway font on the body and form controls (the `html` prefix beats Tailwind's reset). |
| 12-26 | Styles for rich text shown on a page (wrap it in `class="lms-richtext"`): paragraphs, headings, lists, quotes, code blocks, links, editor indent and alignment classes. Needed because Tailwind removes default list and heading styles. |

---

# notifications

## `notifications.html` (134 lines)

| Lines | What it does |
|---|---|
| 29-45 | Heading, "Mark all read" button, the bell. |
| 47 | Error line. |
| 50 | Empty `div` where the table is drawn. |
| 61-63 | `showError`. |
| 66-68 | `safeLink`: only relative in-app paths become links. |
| 70-72 | `actionButton`: small text button. |
| 74-111 | Builds the table with `lmsDataTable`: loads `api/notifications?limit=100`, shades unread rows blue, columns Status, Type, Title (a link if safe), Message, Received (local time), Actions (Mark read / Dismiss). |
| 113-134 | Button handlers. Mark read -> `POST action=read`. Dismiss -> `DELETE`. Mark all -> `POST action=readAll`. Each reloads the table. The page also reloads when the bell fires `lms:notification` or `lms:unread`. Finally `LMS.init()`. |

## `assets/js/components/lms-notifications.js` (351 lines): the live bell

| Lines | What it does |
|---|---|
| 1-22 | Doc: how it stays live. (1) `POST api/notifications/negotiate` for a ticket. (2) Open `ws://.../ws/notifications?ticket=...`. (3) The server pushes `notification`, `unread`, `ready`, `pong`. If the socket cannot open it polls every 30 s and keeps retrying the socket, waiting longer each time (1 s up to 30 s). |
| 34-56 | `safeLink`, `timeAgo` ("5 min ago"), `refreshIcons`. |
| 57-74 | `Bell` constructor: items, unread count, timers. |
| 77-121 | `render`: bell button, red unread badge, dropdown list, "Mark all read", click handlers. Clicking outside closes it. |
| 123-160 | `paint` (draw the list), `setUnread` (update badge and fire `lms:unread`), `toast` (small popup for a new one). |
| 164-203 | HTTP actions: `load`, `markAllRead`, `open` (mark read, then follow the link), `dismiss`. |
| 207-211 | `setMode`: live or polling. |
| 213-269 | `connect` and `openSocket`: negotiate, open the socket, handle messages, handle close. A drop after working reconnects quickly. |
| 271-292 | `onMessage`: a new notification adds to the list, shows a toast, fires `lms:notification`. Starts a ping every few minutes. |
| 294-335 | `connectionFailed`, `scheduleReconnect` (back-off), `startPolling`, `stopPolling`, `stop`. |
| 339-350 | `$.fn.lmsNotifications` and auto-start for every `[data-lms-notifications]`. |

## `assets/js/components/lms-datatable.js` (343 lines): the table

Search, sort, page, load from JSON, all in the browser (fine for a few thousand rows).

| Lines | What it does |
|---|---|
| 1-46 | Doc: column options (`key`, `title`, `type`, `sortable`, `render`...) and table options (`data` or `ajax`, `pageSize`, `search`, `onRowClick`...). `render` output is shown as text unless it returns a jQuery element, so server data cannot inject HTML. |
| 56-68 | `isEmpty`, `compare` (string, number, date, boolean). |
| 70-87 | `DataTable` constructor. |
| 90-162 | `build`: search box, page-size selector, header with sort arrows, body, pager. Wires the events. |
| 166-190 | `setData` and `reload` (re-fetch, keeping search and sort). |
| 193-219 | `matches` (does a row fit the search?) and `compute` (filter, then sort; empty values stay last). |
| 222-284 | `messageRow` (empty / error / retry) and `draw` (header arrows, the current page of rows, "showing x-y of n"). |
| 286-319 | `drawPager`: Previous, a window of page numbers, Next. |
| 320-343 | `destroy` and the jQuery plugin entry. |

---

# shared layout

## `index.html` (31 lines)

A placeholder home page: navbar, "Hello World!", footer.

## `lms-navbar.js` (162 lines) and `lms-sidebar.js` (161 lines) and `lms-footer.js` (89 lines)

All three are **custom HTML elements** (`<lms-navbar>`, ...). The browser calls `connectedCallback` when one is added to the page, and `attributeChangedCallback` when an attribute changes (which is how `LMS.init()` fills in the user name later). Each then re-draws itself.

| File | Lines | What it does |
|---|---|---|
| navbar | 24-33 | Default links if none are given. |
| navbar | 37-47 | `esc` (escape HTML), `safeHref` (blocks `javascript:`), `parseList` (read a JSON attribute or fall back). |
| navbar | 62-69 | `isCurrent`: highlight the link for the current page. |
| navbar | 71-135 | The element: attributes `brand`, `links`, `user-name`, `user-email`, `user-links`... `render` builds the bar and the mobile menu button, then asks Flowbite to wire its menus. |
| navbar | 137-156 | `userMenu`: avatar (or first letter), name, email, dropdown links (this is where "Sign out" lives). |
| sidebar | 72-79 | `allowed`: hide items whose `roles` list does not include the user's role. |
| sidebar | 82-85 | `icon`: a Lucide placeholder that `createIcons()` swaps for an SVG. |
| sidebar | 108-155 | `render`: filters items by role, draws section headings and links (current one highlighted), a "Menu" button for small screens, and the slide-in drawer. |
| footer | 48-84 | Brand, links, and "(c) year brand. All Rights Reserved." |

`roles` in the sidebar only hides things. The server must still check the role on every URL, and it does.
