/**
 * <lms-footer> - reusable footer built with Flowbite/Tailwind classes (always light/white).
 *
 * Attributes (all optional):
 *   brand       Brand text                       default "LMS Redukasyon"
 *   brand-href  Where the brand links to         default "index.html"
 *   links       JSON array: [{"label":"About","href":"#"}]
 *   year        Copyright year                   default current year
 *
 * Example:
 *   <lms-footer links='[{"label":"Privacy","href":"privacy.html"}]'></lms-footer>
 *
 * Requires Tailwind CSS to be loaded before this file. Renders into the light DOM.
 */
(function () {
    'use strict';

    var DEFAULT_LINKS = [
        {label: 'About', href: '#'},
        {label: 'Privacy Policy', href: '#'},
        {label: 'Contact', href: '#'}
    ];

    function esc(value) {
        return String(value == null ? '' : value)
                .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
                .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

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
            console.warn('<lms-footer>: invalid JSON attribute', e);
            return fallback;
        }
    }

    class LmsFooter extends HTMLElement {
        static get observedAttributes() {
            return ['brand', 'brand-href', 'links', 'year'];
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
            var brand = this.getAttribute('brand') || 'LMS Redukasyon';
            var brandHref = safeHref(this.getAttribute('brand-href') || 'index.html');
            var year = this.getAttribute('year') || new Date().getFullYear();
            var links = parseList(this.getAttribute('links'), DEFAULT_LINKS).map(function (l) {
                return '<li><a href="' + esc(safeHref(l.href)) + '" class="hover:underline me-4 md:me-6">' + esc(l.label) + '</a></li>';
            }).join('');

            this.innerHTML =
                '<footer class="bg-white border-t border-gray-200 rounded-none shadow-sm">' +
                '<div class="w-full max-w-screen-xl mx-auto p-4 md:py-6">' +
                '<div class="sm:flex sm:items-center sm:justify-between">' +
                '<a href="' + esc(brandHref) + '" class="flex items-center mb-4 sm:mb-0 space-x-3 rtl:space-x-reverse">' +
                '<span class="self-center text-2xl font-semibold whitespace-nowrap text-gray-900">' + esc(brand) + '</span></a>' +
                '<ul class="flex flex-wrap items-center mb-6 text-sm font-medium text-gray-500 sm:mb-0">' + links + '</ul>' +
                '</div>' +
                '<hr class="my-6 border-gray-200 sm:mx-auto lg:my-8" />' +
                '<span class="block text-sm text-gray-500 sm:text-center">&copy; ' + esc(year) + ' ' +
                '<a href="' + esc(brandHref) + '" class="hover:underline">' + esc(brand) + '</a>. All Rights Reserved.</span>' +
                '</div></footer>';
        }
    }

    if (!customElements.get('lms-footer')) {
        customElements.define('lms-footer', LmsFooter);
    }
})();
