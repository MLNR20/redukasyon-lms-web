/**
 * Reusable course card (jQuery + Tailwind). Companion to lms-card.js, which is the stat card.
 *
 *   $('#grid').append($.lmsCourseCard(course, {showStatus: true, showPublished: canManage, showProgress: !canManage}));
 *
 * `course` is one item of GET api/courses:
 *   {id, title, status (DRAFT|ACTIVE|ARCHIVED), published, teacherName, excerpt, canEdit, coverUrl}
 *   coverUrl is the cover image address, or null (the card then shows a gradient with the title's first letter).
 *
 * Options:
 *   showPublished  Show the Published/Unpublished badge (teachers/admins)  default false
 *   showProgress   Add an empty progress slot for students                  default false
 *                  (fill it later with $.lmsCourseCard.fillProgress($grid, listFromApi))
 *   href           Course link; the course id is appended                   default "course.html?id="
 *   editHref       Edit link; the course id is appended                     default "course-form.html?id="
 *
 * The Edit link and Delete button only appear when course.canEdit is true (the server re-checks every
 * write). Delete is a plain <button data-delete="<id>" data-title="<title>">: handle it with one
 * delegated click handler on the container, e.g. $grid.on('click', '[data-delete]', ...).
 *
 * Everything from the server goes in with .text()/.attr(), never as HTML.
 * Requires jQuery and Tailwind CSS.
 */
(function ($) {
    'use strict';

    var STATUS_STYLE = {
        DRAFT: 'bg-gray-100 text-gray-700',
        ACTIVE: 'bg-green-100 text-green-800',
        ARCHIVED: 'bg-amber-100 text-amber-800'
    };

    function badge(text, style) {
        return $('<span>').addClass('px-2 py-0.5 text-xs font-medium rounded-full ' + style).text(text);
    }

    function statusLabel(status) {
        var s = String(status || 'DRAFT');
        return s.charAt(0) + s.slice(1).toLowerCase();
    }

    /** Progress = quizzes passed out of the course's published quizzes. */
    function progressBar(p) {
        var text = p.passedQuizzes + ' of ' + p.totalQuizzes + (p.totalQuizzes === 1 ? ' quiz' : ' quizzes') + ' passed';
        var done = p.percent >= 100;
        return $('<div>')
                .append($('<div>').addClass('flex justify-between mb-1 text-xs text-gray-500')
                        .append($('<span>').text(text))
                        .append($('<span>').addClass('font-medium ' + (done ? 'text-green-700' : 'text-gray-700')).text(p.percent + '%')))
                .append($('<div>').addClass('w-full h-2 bg-gray-200 rounded-full overflow-hidden')
                        .attr({role: 'progressbar', 'aria-label': 'Course progress', 'aria-valuemin': 0,
                               'aria-valuemax': 100, 'aria-valuenow': p.percent})
                        .append($('<div>').addClass('h-2 rounded-full ' + (done ? 'bg-green-600' : 'bg-blue-600'))
                                .css('width', p.percent + '%')));
    }

    $.lmsCourseCard = function (course, options) {
        var o = $.extend({showPublished: false, showProgress: false,
                          href: 'course.html?id=', editHref: 'course-form.html?id='}, options);
        var id = encodeURIComponent(course.id);

        var $badges = $('<div>').addClass('flex flex-wrap gap-2 mb-3')
                .append(badge(statusLabel(course.status), STATUS_STYLE[course.status] || STATUS_STYLE.DRAFT));
        if (o.showPublished) {
            $badges.append(course.published ? badge('Published', 'bg-blue-100 text-blue-800')
                                            : badge('Unpublished', 'bg-gray-100 text-gray-500'));
        }

        // Cover: the uploaded image, or a soft gradient with the course's first letter.
        var $cover = $('<a>').attr({href: o.href + id, tabindex: '-1', 'aria-hidden': 'true'})
                .addClass('block h-36 overflow-hidden bg-gray-100');
        if (course.coverUrl) {
            $cover.append($('<img>').attr({src: course.coverUrl, alt: '', loading: 'lazy'})
                    .addClass('object-cover w-full h-full'));
        } else {
            $cover.addClass('flex items-center justify-center bg-gradient-to-br from-blue-100 to-indigo-200')
                    .append($('<span>').addClass('text-4xl font-bold text-blue-700 opacity-60')
                            .text(String(course.title || '?').charAt(0).toUpperCase()));
        }

        var $body = $('<div>').addClass('flex flex-col flex-grow p-5')
                .append($badges)
                .append($('<h2>').addClass('text-lg font-semibold text-gray-900')
                        .append($('<a>').addClass('hover:underline').attr('href', o.href + id).text(course.title)))
                .append($('<p>').addClass('mt-1 text-xs text-gray-500').text('by ' + course.teacherName))
                .append($('<p>').addClass('flex-grow mt-2 text-sm text-gray-500').text(course.excerpt || 'No description yet.'));

        if (course.canEdit) {
            $body.append($('<div>').addClass('flex gap-4 mt-4 text-sm font-medium')
                    .append($('<a>').addClass('text-blue-700 hover:underline').attr('href', o.editHref + id).text('Edit'))
                    .append($('<button>').attr('type', 'button').addClass('text-red-600 hover:underline')
                            .attr('data-delete', course.id).attr('data-title', course.title).text('Delete')));
        }
        if (o.showProgress) {
            $body.append($('<div>').addClass('mt-4 progress-slot').attr('data-course', course.id));
        }
        return $('<div>').addClass('flex flex-col overflow-hidden bg-white border border-gray-200 rounded-lg shadow-sm')
                .append($cover).append($body);
    };

    /** Fills every .progress-slot inside $container from the api/course-progress list. */
    $.lmsCourseCard.fillProgress = function ($container, progressList) {
        var byCourse = {};
        $.each(progressList, function (_, p) { byCourse[p.courseId] = p; });
        $container.find('.progress-slot').each(function () {
            var p = byCourse[$(this).attr('data-course')];
            $(this).empty().append(p ? progressBar(p)
                                     : $('<p>').addClass('text-xs text-gray-400').text('No quizzes yet'));
        });
    };
})(jQuery);
