/**
 * Reusable rich text editor (Quill 2 + jQuery) that keeps a <textarea> in sync,
 * so a normal form post sends the HTML.
 *
 * Declarative - any textarea with data-lms-rich-text becomes an editor on page load:
 *   <textarea name="description" data-lms-rich-text data-placeholder="Describe the course"
 *             data-height="240"></textarea>
 *
 * Programmatic:
 *   $('#description').lmsRichText({placeholder: 'Describe the course', height: 240});
 *   $('#description').lmsRichText('html');          // current HTML ('' when empty)
 *
 * The textarea is hidden and always holds the current HTML (empty string when the
 * editor is empty), so required-checks and form posts keep working.
 * The server MUST still sanitize what it receives (see HtmlSanitizer on the Java side).
 *
 * Include before this file:
 *   <link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/quill@2.0.3/dist/quill.snow.css">
 *   <script src="https://cdn.jsdelivr.net/npm/quill@2.0.3/dist/quill.js"></script>
 *   jQuery
 */
(function ($) {
    'use strict';

    var TOOLBAR = [
        [{header: [1, 2, 3, false]}],
        ['bold', 'italic', 'underline', 'strike'],
        [{list: 'ordered'}, {list: 'bullet'}],
        ['blockquote', 'code-block', 'link'],
        ['clean']
    ];

    function toHtml(quill) {
        // Quill's empty value is <p><br></p>; report that as ''.
        return quill.getText().trim().length === 0 ? '' : quill.root.innerHTML;
    }

    $.fn.lmsRichText = function (arg) {
        if (typeof window.Quill !== 'function') {
            console.warn('lmsRichText: Quill is not loaded');
            return this;
        }

        if (arg === 'html') {
            var first = this.first().data('lmsQuill');
            return first ? toHtml(first) : '';
        }

        return this.each(function () {
            var $ta = $(this);
            if ($ta.data('lmsQuill')) {
                return; // already initialised
            }
            var options = $.extend({
                placeholder: $ta.attr('data-placeholder') || '',
                height: parseInt($ta.attr('data-height'), 10) || 200
            }, typeof arg === 'object' ? arg : {});

            var $editor = $('<div>').css({height: options.height + 'px'});
            var $wrap = $('<div>').addClass('lms-rich-text bg-white').insertBefore($ta).append($editor);
            $ta.hide();

            var quill = new window.Quill($editor[0], {
                theme: 'snow',
                placeholder: options.placeholder,
                modules: {toolbar: TOOLBAR}
            });

            // Initial value (e.g. editing an existing course). It was sanitized by the server.
            var initial = $.trim($ta.val());
            if (initial) {
                quill.clipboard.dangerouslyPasteHTML(initial);
            }

            function sync() {
                $ta.val(toHtml(quill));
            }
            quill.on('text-change', sync);
            $ta.closest('form').on('submit.lmsRichText', sync); // belt and braces
            sync();

            $ta.data('lmsQuill', quill).data('lmsRichTextWrap', $wrap);
        });
    };

    $(function () {
        $('textarea[data-lms-rich-text]').lmsRichText();
    });
})(jQuery);
