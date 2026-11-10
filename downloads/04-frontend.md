# 4. Front end

No build step: plain HTML pages in `src/main/webapp/` load jQuery, Tailwind CSS, Flowbite and Lucide from CDNs and our own
scripts from `assets/js/`.

## Pages

| Page | Who | What it does |
|------|-----|--------------|
| `index.html` | everyone | Landing page |
| `login.html`, `register.html` | everyone | Sign in / sign up (`register.html` shows server errors from `?error=`) |
| `dashboard.html` | signed in | Welcome, stat cards (admin numbers), notification bell |
| `courses.html` | signed in | Course cards; New/Edit/Delete according to `canEdit` |
| `course.html?id=` | signed in | One course, its rich-text description and its modules |
| `course-form.html[?id=]` | teacher/admin | Create or edit a course (admins also pick the teacher) |
| `module-form.html?courseId=` or `?id=` | teacher/admin | Create or edit a module |
| `notifications.html` | signed in | All notifications in a data table |

The pages after `login.html` are protected by `AuthFilter`. When you add a page that needs sign-in, add its path to the
`@WebFilter` list in `web/AuthFilter.java`.

## Shared page setup: `assets/js/lms-session.js`

```js
LMS.init().done(function (me) { /* me = {firstName, lastName, username, role, ...} */ });
```

Loads `/api/me`, fills the navbar user menu, gives `<lms-sidebar id="sidebar">` its menu items and the user's role, and
sends the browser to `login.html` on `401`. Also: `LMS.canManage(me)`, `LMS.isAdmin(me)`, `LMS.param('id')`,
`LMS.errorMessage(xhr)`. The sidebar menu is defined once here (`SIDEBAR_ITEMS`).

## Reusable components (`assets/js/components/`)

All insert server data with `.text()`, never as HTML.

### `lms-navbar.js`, `lms-footer.js`: custom elements

`<lms-navbar links='[...]' user-name="..." user-email="..." user-links='[...]'>`; `<lms-footer>`.

### `lms-sidebar.js`: custom element

```html
<lms-sidebar id="sidebar" heading="Menu" user-role="ADMIN"
  items='[{"label":"Dashboard","href":"dashboard.html","icon":"layout-dashboard"},
          {"section":"Administration","roles":["ADMIN"]},
          {"label":"Users","href":"#","icon":"users","roles":["ADMIN"]}]'></lms-sidebar>
```

`icon` is any [Lucide](https://lucide.dev/icons) name. Entries with `roles` are hidden unless `user-role` matches.
That only hides things in the UI; the server decides what is allowed.

### `lms-card.js`: stat card (jQuery plugin)

```html
<div data-lms-card data-title="Students" data-icon="graduation-cap" data-tone="green" data-value="-"></div>
```
```js
$('#box').lmsCard({title: 'Courses', value: 12, icon: 'book-open', tone: 'blue', href: 'courses.html'});
$('#box').lmsCard('set', {value: 13});
```
Tones: `blue`, `green`, `amber`, `red`, `gray`.

### `lms-rich-text.js`: rich text editor (Quill + jQuery)

```html
<textarea id="description" name="description" data-placeholder="Describe..." data-height="260"></textarea>
```
```js
$('#description').val(existingHtml);          // before starting the editor
$('#description').lmsRichText({height: 260});  // or add data-lms-rich-text to auto-start
$('#description').lmsRichText('html');         // current HTML, '' when empty
```
Needs Quill's CSS and JS (see `course-form.html`). The server must still clean the HTML (it does).
To display saved HTML wrap it in `<div class="lms-richtext">` (styles are in `lms.css`).

### `lms-datatable.js`: data table (jQuery plugin)

Search box, sortable columns, paging, page size, loading and error states, all in the browser.

```js
$('#users').lmsDataTable({
  columns: [
    {key: 'name', title: 'Name', sortable: true},
    {key: 'age', title: 'Age', sortable: true, type: 'number'},
    {key: 'joined', title: 'Joined', sortable: true, type: 'date'},
    {title: 'Actions', render: function (value, row) { return $('<a>').attr('href', 'edit?id=' + row.id).text('Edit'); }}
  ],
  ajax: {url: 'api/users', dataSrc: function (json) { return json.items; }},   // or data: [ ... ]
  pageSize: 10
});
$('#users').lmsDataTable('reload');   // also: 'setData', rows  /  'getData'  /  'destroy'
```

* `render(value, row)` returns text (shown as text) or a jQuery element for links/buttons/badges. HTML strings are never
  interpreted.
* Column `type`: `string` (default), `number`, `date`, `boolean`. `searchText(row)` makes a render-only column searchable.
* Other options: `pageSizes`, `search`, `emptyText`, `noMatchText`, `rowClass(row)`, `onRowClick(row, $tr, event)`.
* Everything is filtered, sorted and paged in the browser, so use it for lists up to a few thousand rows.
* See `notifications.html` for a full example.

### `lms-notifications.js`: live notification bell (jQuery plugin)

```html
<div data-lms-notifications class="relative"></div>
```

Shows an unread badge, a dropdown with the latest ten, "Mark all read", a toast when something arrives live, and a
status dot (green live, amber polling, grey offline). It negotiates a ticket and opens the WebSocket; on failure it retries
with back-off (1 s up to 30 s) and polls every 30 s meanwhile. It fires `lms:notification` and `lms:unread` events on
`document`, which `notifications.html` uses to refresh its table.
Needs jQuery, Lucide and a signed-in session.
