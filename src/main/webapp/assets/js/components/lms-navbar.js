/**
 * <lms-navbar> - reusable navigation bar built with Flowbite (Tailwind CSS).
 *
 * Attributes (all optional):
 *   brand       Brand text                          default "LMS Redukasyon"
 *   brand-href  Where the brand links to            default "index.html"
 *   logo        URL of a logo image                 default none
 *   links       JSON array: [{"label":"Home","href":"index.html"}]
 *   user-name   Shows a user dropdown when set
 *   user-email  Secondary line in the user dropdown
 *   user-avatar Avatar image URL                    default initial-letter badge
 *   user-links  JSON array for dropdown items, same shape as `links`
 *
 * Example:
 *   <lms-navbar user-name="Juan Dela Cruz" user-email="juan@example.com"
 *               links='[{"label":"Home","href":"index.html"}]'></lms-navbar>
 *
 * Requires Tailwind CSS and Flowbite JS to be loaded (with `defer`) before this file.
 * The component renders into the light DOM so Tailwind classes apply.
 */
(function () {
    'use strict';

    var DEFAULT_LINKS = [
        {label: 'Home', href: 'index.html'},
        {label: 'Courses', href: '#'},
        {label: 'About', href: '#'}
    ];
    var DEFAULT_USER_LINKS = [
        {label: 'Profile', href: '#'},
        {label: 'Settings', href: '#'},
        {label: 'Sign out', href: '#'}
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
            console.warn('<lms-navbar>: invalid JSON attribute', e);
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

    class LmsNavbar extends HTMLElement {
        static get observedAttributes() {
            return ['brand', 'brand-href', 'logo', 'links', 'user-name', 'user-email', 'user-avatar', 'user-links'];
        }

        constructor() {
            super();
            this._id = 'lms-navbar-' + (++instanceCount);
        }

        connectedCallback() {
            this.render();
        }

        attributeChangedCallback(name, oldValue, newValue) {
            if (this.isConnected && oldValue !== newValue) {
                this.render();
            }
        }

        render() {
            var id = this._id;
            var brand = this.getAttribute('brand') || 'LMS Redukasyon';
            var brandHref = safeHref(this.getAttribute('brand-href') || 'index.html');
            var logo = this.getAttribute('logo');
            var links = parseList(this.getAttribute('links'), DEFAULT_LINKS);
            var userName = this.getAttribute('user-name');

            var linkItems = links.map(function (l) {
                var current = isCurrent(l.href);
                var cls = current
                        ? 'block py-2 px-3 text-white bg-blue-700 rounded md:bg-transparent md:text-blue-700 md:p-0'
                        : 'block py-2 px-3 text-gray-900 rounded hover:bg-gray-100 md:hover:bg-transparent md:hover:text-blue-700 md:p-0';
                return '<li><a href="' + esc(safeHref(l.href)) + '" class="' + cls + '"' +
                        (current ? ' aria-current="page"' : '') + '>' + esc(l.label) + '</a></li>';
            }).join('');

            this.innerHTML =
                '<nav class="bg-white border-gray-200">' +
                '<div class="max-w-screen-xl flex flex-wrap items-center justify-between mx-auto p-4">' +
                '<a href="' + esc(brandHref) + '" class="flex items-center space-x-3 rtl:space-x-reverse">' +
                (logo ? '<img src="' + esc(logo) + '" class="h-8" alt="' + esc(brand) + ' logo" />' : '') +
                '<span class="self-center text-2xl font-semibold whitespace-nowrap">' + esc(brand) + '</span>' +
                '</a>' +
                '<div class="flex items-center md:order-2 space-x-3 rtl:space-x-reverse">' +
                (userName ? this.userMenu(id, userName) : '') +
                '<button data-collapse-toggle="' + id + '-menu" type="button" ' +
                'class="inline-flex items-center p-2 w-10 h-10 justify-center text-sm text-gray-500 rounded-lg md:hidden hover:bg-gray-100 focus:outline-none focus:ring-2 focus:ring-gray-200" ' +
                'aria-controls="' + id + '-menu" aria-expanded="false">' +
                '<span class="sr-only">Open main menu</span>' +
                '<svg class="w-5 h-5" aria-hidden="true" xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 17 14">' +
                '<path stroke="currentColor" stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M1 1h15M1 7h15M1 13h15"/>' +
                '</svg></button>' +
                '</div>' +
                '<div class="hidden w-full md:block md:w-auto md:order-1" id="' + id + '-menu">' +
                '<ul class="font-medium flex flex-col p-4 md:p-0 mt-4 border border-gray-100 rounded-lg bg-gray-50 md:flex-row md:space-x-8 rtl:space-x-reverse md:mt-0 md:border-0 md:bg-white">' +
                linkItems + '</ul></div>' +
                '</div></nav>';

            // Flowbite wires data-* attributes on DOMContentLoaded; only re-init when
            // we render after that point (e.g. attribute changes at runtime).
            if (document.readyState !== 'loading' && typeof window.initFlowbite === 'function') {
                window.initFlowbite();
            }
        }

        userMenu(id, userName) {
            var email = this.getAttribute('user-email');
            var avatar = this.getAttribute('user-avatar');
            var items = parseList(this.getAttribute('user-links'), DEFAULT_USER_LINKS).map(function (l) {
                return '<li><a href="' + esc(safeHref(l.href)) + '" class="block px-4 py-2 text-sm text-gray-700 hover:bg-gray-100">' +
                        esc(l.label) + '</a></li>';
            }).join('');
            var initial = esc(userName.trim().charAt(0).toUpperCase() || '?');
            var avatarHtml = avatar
                    ? '<img class="w-8 h-8 rounded-full" src="' + esc(avatar) + '" alt="' + esc(userName) + '">'
                    : '<span class="flex items-center justify-center w-8 h-8 rounded-full bg-blue-600 text-white text-sm font-medium">' + initial + '</span>';

            return '<button type="button" class="flex text-sm bg-gray-800 rounded-full md:me-0 focus:ring-4 focus:ring-gray-300" ' +
                    'id="' + id + '-user-btn" aria-expanded="false" data-dropdown-toggle="' + id + '-user-menu" data-dropdown-placement="bottom">' +
                    '<span class="sr-only">Open user menu</span>' + avatarHtml + '</button>' +
                    '<div class="z-50 hidden my-4 text-base list-none bg-white divide-y divide-gray-100 rounded-lg shadow" id="' + id + '-user-menu">' +
                    '<div class="px-4 py-3"><span class="block text-sm text-gray-900">' + esc(userName) + '</span>' +
                    (email ? '<span class="block text-sm text-gray-500 truncate">' + esc(email) + '</span>' : '') +
                    '</div><ul class="py-2" aria-labelledby="' + id + '-user-btn">' + items + '</ul></div>';
        }
    }

    if (!customElements.get('lms-navbar')) {
        customElements.define('lms-navbar', LmsNavbar);
    }
})();
