/**
 * Reusable stat card, built with jQuery + Tailwind and Lucide icons.
 *
 * Declarative - put data attributes on any element, cards are created on page load:
 *   <div data-lms-card data-title="Students" data-icon="users" data-tone="blue"
 *        data-value="-" data-description="Active accounts" data-href="students.html"></div>
 *
 * Programmatic:
 *   $('#box').lmsCard({title: 'Courses', value: 12, icon: 'book-open', tone: 'green'});
 *   $('#box').lmsCard('set', {value: 13});          // update (merges into the current options)
 *   $('#grid').append($.lmsCard({title: 'Teachers', value: 4, icon: 'graduation-cap'}));
 *
 * Options:
 *   title        Label shown above the value
 *   value        Big number/text                     default "-"
 *   description  Small line under the value          optional
 *   icon         Lucide icon name (lucide.dev/icons) optional
 *   tone         blue | green | amber | red | gray   default "blue" (icon badge colour)
 *   href         Makes the whole card a link         optional
 *
 * Text is always inserted with .text(), never as HTML, so values from the server are safe.
 * Requires jQuery; icons need the Lucide UMD script (window.lucide) loaded first,
 * and Tailwind CSS for styling.
 */
(function ($) {
    'use strict';

    var DEFAULTS = {title: '', value: '-', description: '', icon: '', tone: 'blue', href: ''};
    var TONES = {
        blue: 'bg-blue-100 text-blue-600',
        green: 'bg-green-100 text-green-600',
        amber: 'bg-amber-100 text-amber-600',
        red: 'bg-red-100 text-red-600',
        gray: 'bg-gray-100 text-gray-600'
    };

    // Block javascript:/data: URLs coming from attribute data.
    function safeHref(href) {
        var h = $.trim(String(href));
        return /^(javascript|data|vbscript):/i.test(h) ? '#' : h;
    }

    function readData($el) {
        var found = {};
        $.each(['title', 'value', 'description', 'icon', 'tone', 'href'], function (_, key) {
            var v = $el.attr('data-' + key);
            if (v !== undefined) {
                found[key] = v;
            }
        });
        return found;
    }

    function build(o) {
        var $card = $(o.href ? '<a>' : '<div>')
                .addClass('block h-full p-5 bg-white border border-gray-200 rounded-lg shadow-sm');
        if (o.href) {
            $card.attr('href', safeHref(o.href)).addClass('hover:bg-gray-50');
        }

        var $text = $('<div>').addClass('min-w-0')
                .append($('<p>').addClass('text-sm font-medium text-gray-500').text(o.title))
                .append($('<p>').addClass('mt-2 text-3xl font-bold text-gray-900').text(o.value));
        if (o.description) {
            $text.append($('<p>').addClass('mt-1 text-xs text-gray-500').text(o.description));
        }

        var $row = $('<div>').addClass('flex items-start justify-between gap-3').append($text);
        if (o.icon) {
            var tone = TONES.hasOwnProperty(o.tone) ? TONES[o.tone] : TONES.blue;
            var iconName = String(o.icon).toLowerCase().replace(/[^a-z0-9-]/g, '');
            $row.append($('<span>').addClass('flex items-center justify-center w-10 h-10 rounded-lg shrink-0 ' + tone)
                    .append($('<i>').attr('data-lucide', iconName).addClass('w-5 h-5')));
        }
        return $card.append($row);
    }

    function refreshIcons() {
        if (window.lucide && typeof window.lucide.createIcons === 'function') {
            window.lucide.createIcons();
        }
    }

    $.fn.lmsCard = function (arg, extra) {
        this.each(function () {
            var $el = $(this);
            var opts = arg === 'set'
                    ? $.extend({}, DEFAULTS, $el.data('lmsCardOptions'), extra)
                    : $.extend({}, DEFAULTS, readData($el), arg);
            opts.value = opts.value == null ? '-' : String(opts.value);
            $el.data('lmsCardOptions', opts).empty().append(build(opts));
        });
        refreshIcons();
        return this;
    };

    /** Creates a detached card: $('#grid').append($.lmsCard({...})). */
    $.lmsCard = function (options) {
        return $('<div>').lmsCard(options);
    };

    $(function () {
        $('[data-lms-card]').lmsCard();
    });
})(jQuery);
