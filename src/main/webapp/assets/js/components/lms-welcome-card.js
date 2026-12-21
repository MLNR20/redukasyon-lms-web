/**
 * <lms-welcome-card> - two columns: a month calendar on the left, a gradient greeting card on the right.
 * On small screens the columns stack, calendar first.
 *
 * Attributes:
 *   first-name, last-name   shown as "Welcome, Last, First"
 *
 * Example:
 *   <lms-welcome-card first-name="Juan" last-name="Dela Cruz"></lms-welcome-card>
 *
 * The calendar opens on the current month with today highlighted; the arrows move between months.
 * Requires Tailwind CSS to be loaded. Renders into the light DOM so Tailwind classes apply.
 */
(function () {
    'use strict';

    var WEEKDAYS = ['Su', 'Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa'];
    var ARROW = 'w-7 h-7 rounded-full text-gray-600 hover:bg-gray-100 focus:outline-none focus:ring-2 focus:ring-blue-300';

    function esc(value) {
        return String(value == null ? '' : value)
                .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
                .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    function calendar(month) {
        var year = month.getFullYear();
        var index = month.getMonth();
        var today = new Date();
        var title = month.toLocaleDateString(undefined, {month: 'long', year: 'numeric'});

        var cells = WEEKDAYS.map(function (d) {
            return '<span class="py-1 font-semibold text-gray-400">' + d + '</span>';
        });
        for (var blank = new Date(year, index, 1).getDay(); blank > 0; blank--) {
            cells.push('<span></span>');
        }
        var days = new Date(year, index + 1, 0).getDate(); // day 0 of the next month = last day of this one
        for (var day = 1; day <= days; day++) {
            var isToday = day === today.getDate() && index === today.getMonth() && year === today.getFullYear();
            cells.push('<span class="flex items-center justify-center w-7 h-7 mx-auto rounded-full '
                    + (isToday ? 'bg-blue-700 text-white font-bold" aria-current="date' : 'text-gray-700')
                    + '">' + day + '</span>');
        }

        return '<div class="flex items-center justify-between mb-2">'
                + '<button type="button" data-step="-1" class="' + ARROW + '" aria-label="Previous month">&#8249;</button>'
                + '<p class="text-sm font-semibold text-gray-900" aria-live="polite">' + esc(title) + '</p>'
                + '<button type="button" data-step="1" class="' + ARROW + '" aria-label="Next month">&#8250;</button>'
                + '</div>'
                + '<div class="grid grid-cols-7 gap-y-1 text-xs text-center">' + cells.join('') + '</div>';
    }

    class LmsWelcomeCard extends HTMLElement {
        static get observedAttributes() {
            return ['first-name', 'last-name'];
        }

        constructor() {
            super();
            var now = new Date();
            this._month = new Date(now.getFullYear(), now.getMonth(), 1);
            this.addEventListener('click', function (e) {
                var button = e.target.closest('[data-step]');
                if (button) {
                    var step = Number(button.getAttribute('data-step'));
                    this._month = new Date(this._month.getFullYear(), this._month.getMonth() + step, 1);
                    this.querySelector('[data-calendar]').innerHTML = calendar(this._month);
                    this.querySelector('[data-step="' + step + '"]').focus(); // the redraw replaced the button
                }
            });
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
            var name = [this.getAttribute('last-name'), this.getAttribute('first-name')]
                    .filter(Boolean).join(', ');
            var date = new Date().toLocaleDateString(undefined, {weekday: 'long', month: 'long', day: 'numeric'});

            this.innerHTML =
                    '<div class="grid gap-4 md:grid-cols-[18rem_1fr]">'
                    + '<div data-calendar class="p-4 bg-white border border-gray-200 rounded-xl shadow-sm">'
                    + calendar(this._month) + '</div>'
                    + '<section class="flex flex-col justify-center min-w-0 p-6 text-white rounded-xl shadow-md '
                    + 'bg-gradient-to-r from-blue-700 via-indigo-600 to-purple-600">'
                    + '<p class="text-lg text-blue-100">Welcome,</p>'
                    + '<h2 class="text-3xl font-bold break-words">' + esc(name) + '</h2>'
                    + '<p class="mt-2 text-sm text-blue-100">' + esc(date) + '</p>'
                    + '</section></div>';
        }
    }

    if (!customElements.get('lms-welcome-card')) {
        customElements.define('lms-welcome-card', LmsWelcomeCard);
    }
})();
