/**
 * <lms-sidebar> - reusable sidebar navigation built with Flowbite (Tailwind CSS).
 * Fixed off-canvas drawer on small screens (opened by a "Menu" button the
 * component renders itself), a normal column from the lg breakpoint up.
 *
 * Attributes (all optional):
 *   heading   Small title above the menu                 default "Menu"
 *   items     JSON array of entries:
 *               link:    {"label":"Courses","href":"courses.html","icon":"book","badge":"3","roles":["ADMIN","TEACHER"]}
 *               section: {"section":"Management"}          (a small heading; also supports "roles")
 *             icon is any Lucide icon name (lucide.dev/icons), e.g. layout-dashboard, users
 *   user-role Current user's role, e.g. "TEACHER". Entries with a "roles" list are
 *             hidden unless it contains this role. Entries without "roles" always show.
 *   user-permissions  JSON array of the user's permission codes, e.g. ["ROLE_VIEW"]. An entry with a
 *             "permissions" list shows if the user holds any of them. An entry with both "roles" and
 *             "permissions" shows when either matches.
 *
 * Example:
 *   <lms-sidebar user-role="ADMIN" items='[
 *     {"label":"Dashboard","href":"dashboard.html","icon":"layout-dashboard"},
 *     {"section":"Management","roles":["ADMIN"]},
 *     {"label":"Users","href":"users.html","icon":"users","roles":["ADMIN"]}
 *   ]'></lms-sidebar>
 *
 * NOTE: "roles" only decides what is SHOWN. The server must still check the role
 * on every protected page/endpoint.
 *
 * Requires Tailwind CSS and Flowbite JS to be loaded (with `defer`) before this file,
 * and the Lucide UMD script (window.lucide) for the icons.
 * Renders into the light DOM so Tailwind classes apply.
 */
(function () {
    'use strict';

    var DEFAULT_ITEMS = [
        {label: 'Dashboard', href: 'dashboard.html', icon: 'layout-dashboard'}
    ];

    var instanceCount = 0;

    function esc(value) {
        return String(value == null ? '' : value)
                .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
                .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    // Block javascript:/data: URLs coming from attribute data.
    function safeHref(href) {
        var h = String(href == null ? '#' : href).trim();
        return /^(javascript|data|vbscript):/i.test(h) ? '#' : h;
    }

    function parseList(raw, fallback) {
        if (!raw) {
            return fallback;
        }
        try {
            var parsed = JSON.parse(raw);
            return Array.isArray(parsed) ? parsed : fallback;
        } catch (e) {
            console.warn('<lms-sidebar>: invalid JSON attribute', e);
            return fallback;
        }
    }

    function isCurrent(href) {
        if (!href || href === '#') {
            return false;
        }
        var target = new URL(href, document.baseURI).pathname.replace(/\/index\.html$/, '/');
        var here = location.pathname.replace(/\/index\.html$/, '/');
        return target === here;
    }

    // An entry shows when it has no restriction, or the user matches one: the role is in "roles", or
    // the user holds one of the codes in "permissions". (An entry with both shows for either.)
    function allowed(item, role, permissions) {
        if (!item) {
            return true;
        }
        var hasRoles = Array.isArray(item.roles);
        var hasPermissions = Array.isArray(item.permissions);
        if (!hasRoles && !hasPermissions) {
            return true;
        }
        if (hasRoles && !!role && item.roles.some(function (r) { return String(r).toUpperCase() === role; })) {
            return true;
        }
        return hasPermissions && item.permissions.some(function (p) {
            return permissions.indexOf(String(p).toUpperCase()) >= 0;
        });
    }

    // Lucide icon placeholder; lucide.createIcons() swaps it for the real <svg>.
    function icon(name) {
        var safe = String(name || 'circle').toLowerCase().replace(/[^a-z0-9-]/g, '') || 'circle';
        return '<i data-lucide="' + safe + '" class="w-5 h-5 shrink-0 text-gray-500 group-hover:text-gray-900"></i>';
    }

    class LmsSidebar extends HTMLElement {
        static get observedAttributes() {
            return ['heading', 'items', 'user-role', 'user-permissions'];
        }

        constructor() {
            super();
            this._id = 'lms-sidebar-' + (++instanceCount);
        }

        connectedCallback() {
            this.classList.add('block', 'lg:w-64', 'lg:shrink-0');
            this.render();
        }

        attributeChangedCallback(name, oldValue, newValue) {
            if (this.isConnected && oldValue !== newValue) {
                this.render();
            }
        }

        render() {
            var id = this._id;
            var heading = this.getAttribute('heading') || 'Menu';
            var role = (this.getAttribute('user-role') || '').trim().toUpperCase();
            var items = parseList(this.getAttribute('items'), DEFAULT_ITEMS);
            var permissions = parseList(this.getAttribute('user-permissions'), []).map(function (p) {
                return String(p).toUpperCase();
            });

            var rows = items.filter(function (item) {
                return allowed(item, role, permissions);
            }).map(function (item) {
                if (item.section) {
                    return '<li class="px-2 pt-4 pb-1 text-xs font-semibold tracking-wide text-gray-400 uppercase">' +
                            esc(item.section) + '</li>';
                }
                var current = isCurrent(item.href);
                var cls = 'group flex items-center p-2 rounded-lg ' +
                        (current ? 'bg-blue-50 text-blue-700 font-medium' : 'text-gray-900 hover:bg-gray-100');
                return '<li><a href="' + esc(safeHref(item.href)) + '" class="' + cls + '"' +
                        (current ? ' aria-current="page"' : '') + '>' +
                        icon(item.icon) +
                        '<span class="flex-1 ms-3 whitespace-nowrap">' + esc(item.label) + '</span>' +
                        (item.badge ? '<span class="inline-flex items-center justify-center px-2 ms-3 text-xs font-medium text-blue-800 bg-blue-100 rounded-full">' +
                                esc(item.badge) + '</span>' : '') +
                        '</a></li>';
            }).join('');

            this.innerHTML =
                '<button data-drawer-target="' + id + '" data-drawer-toggle="' + id + '" aria-controls="' + id + '" type="button" ' +
                'class="inline-flex items-center p-2 mt-2 text-sm text-gray-600 rounded-lg lg:hidden hover:bg-gray-100 focus:outline-none focus:ring-2 focus:ring-gray-200">' +
                '<span class="sr-only">Open sidebar</span>' +
                '<svg class="w-6 h-6" aria-hidden="true" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2" stroke-linecap="round">' +
                '<path d="M4 6h16M4 12h16M4 18h10"/></svg></button>' +
                '<aside id="' + id + '" class="fixed top-0 left-0 z-40 w-64 h-screen transition-transform -translate-x-full lg:translate-x-0 lg:static lg:h-auto" ' +
                'aria-label="Sidebar">' +
                '<div class="h-full px-3 py-4 overflow-y-auto bg-white border-r border-gray-200 lg:rounded-lg lg:border">' +
                '<p class="px-2 mb-2 text-sm font-semibold text-gray-500">' + esc(heading) + '</p>' +
                '<ul class="space-y-1 font-medium">' + rows + '</ul>' +
                '</div></aside>';

            if (window.lucide && typeof window.lucide.createIcons === 'function') {
                window.lucide.createIcons();
            }

            // Flowbite wires data-* attributes on DOMContentLoaded; only re-init when
            // we render after that point (e.g. attribute changes at runtime).
            if (document.readyState !== 'loading' && typeof window.initFlowbite === 'function') {
                window.initFlowbite();
            }
        }
    }

    if (!customElements.get('lms-sidebar')) {
        customElements.define('lms-sidebar', LmsSidebar);
    }
})();
