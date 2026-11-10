/**
 * Reusable data table (jQuery + Tailwind): search, sorting, paging, loading from JSON.
 *
 *   <div id="users"></div>
 *   $('#users').lmsDataTable({
 *     columns: [
 *       {key: 'name',  title: 'Name', sortable: true},
 *       {key: 'age',   title: 'Age',  sortable: true, type: 'number', className: 'text-right'},
 *       {key: 'joined', title: 'Joined', sortable: true, type: 'date'},
 *       {title: 'Actions', render: function (value, row) { return $('<a>').attr('href', 'edit?id=' + row.id).text('Edit'); }}
 *     ],
 *     ajax: {url: 'api/users', dataSrc: function (json) { return json.items; }},   // or data: [...]
 *     pageSize: 10
 *   });
 *
 * Column options
 *   key         property of the row to show/sort/search (omit for a display-only column)
 *   title       header text
 *   type        'string' (default) | 'number' | 'date' | 'boolean'  - how sorting compares values
 *   sortable    click the header to sort                           default false
 *   searchable  include in the search box                          default true when it has a key
 *   searchText  function(row) -> text to search, for columns that only have a render function
 *   className   extra Tailwind classes for the header and cells
 *   render      function(value, row) -> string (shown as TEXT) or a jQuery element / DOM node
 *               (for links, buttons, badges). HTML strings are never interpreted, so data from the
 *               server cannot inject markup.
 *
 * Table options
 *   data / ajax   rows to show: an array, or {url, dataSrc, data, method}. dataSrc turns the JSON response
 *                 into the array (default: the response itself must be an array).
 *   pageSize      rows per page (default 10);  pageSizes: choices in the selector (default [5,10,25,50])
 *   search        show the search box (default true);  searchPlaceholder
 *   emptyText     text when there are no rows;  noMatchText: when the search matches nothing
 *   rowClass      function(row) -> extra classes for a row
 *   onRowClick    function(row, $tr, event) - rows become clickable (clicks on links/buttons inside are ignored)
 *   ariaLabel     accessible name of the table
 *
 * Methods:  $('#users').lmsDataTable('reload')            re-fetch (ajax) and redraw, keeping search/sort
 *           $('#users').lmsDataTable('setData', rows)      replace the rows
 *           $('#users').lmsDataTable('getData')            the current rows (all of them)
 *           $('#users').lmsDataTable('destroy')
 * Event on the host element after every draw:  lmsdt:draw
 *
 * Sorting, searching and paging happen in the browser, so it suits lists up to a few thousand rows.
 * Icons inside render() output work if Lucide (window.lucide) is on the page.
 */
(function ($) {
    'use strict';

    var DEFAULTS = {
        columns: [], data: null, ajax: null, pageSize: 10, pageSizes: [5, 10, 25, 50],
        search: true, searchPlaceholder: 'Search...', emptyText: 'No data.', noMatchText: 'Nothing matches your search.',
        rowClass: null, onRowClick: null, ariaLabel: 'Data table'
    };

    function isEmpty(v) {
        return v === null || v === undefined || v === '';
    }

    function compare(a, b, type) {
        if (isEmpty(a) && isEmpty(b)) { return 0; }
        if (isEmpty(a)) { return 1; }  // empty values always last when ascending
        if (isEmpty(b)) { return -1; }
        if (type === 'number') { return Number(a) - Number(b); }
        if (type === 'date') { return Date.parse(a) - Date.parse(b); }
        if (type === 'boolean') { return (a ? 1 : 0) - (b ? 1 : 0); }
        return String(a).localeCompare(String(b), undefined, {sensitivity: 'base', numeric: true});
    }

    function DataTable($host, options) {
        this.$host = $host;
        this.opts = $.extend({}, DEFAULTS, options);
        this.rows = [];
        this.query = '';
        this.sortIndex = -1;
        this.sortDir = 1;
        this.page = 0;
        this.pageSize = this.opts.pageSize;
        this.state = 'loading'; // loading | error | ready
        this.build();
        if (this.opts.ajax) {
            this.reload();
        } else {
            this.setData(this.opts.data || []);
        }
    }

    // ------------------------------------------------------------------ structure

    DataTable.prototype.build = function () {
        var self = this;
        this.$search = $('<input>').attr({type: 'search', placeholder: this.opts.searchPlaceholder, 'aria-label': 'Search'})
                .addClass('block w-full sm:w-64 p-2 text-sm text-gray-900 bg-gray-50 border border-gray-300 rounded-lg focus:ring-blue-500 focus:border-blue-500');
        this.$size = $('<select>').attr('aria-label', 'Rows per page')
                .addClass('p-2 text-sm text-gray-900 bg-gray-50 border border-gray-300 rounded-lg focus:ring-blue-500 focus:border-blue-500');
        $.each(this.opts.pageSizes, function (_, n) {
            self.$size.append($('<option>').val(n).text(n + ' / page'));
        });
        if ($.inArray(this.pageSize, this.opts.pageSizes) < 0) {
            this.$size.append($('<option>').val(this.pageSize).text(this.pageSize + ' / page'));
        }
        this.$size.val(String(this.pageSize));

        this.$head = $('<tr>');
        $.each(this.opts.columns, function (i, col) {
            var $th = $('<th>').attr('scope', 'col').addClass('px-4 py-3 font-semibold ' + (col.className || ''));
            if (col.sortable && !isEmpty(col.key)) {
                $th.append($('<button>').attr({type: 'button', 'data-sort': i}).addClass('inline-flex items-center gap-1 uppercase hover:text-gray-900')
                        .append($('<span>').text(col.title || ''))
                        .append($('<span>').attr('data-arrow', i).attr('aria-hidden', 'true').addClass('text-gray-400')));
            } else {
                $th.text(col.title || '');
            }
            self.$head.append($th);
        });
        this.$body = $('<tbody>').addClass('divide-y divide-gray-100');
        this.$table = $('<table>').attr('aria-label', this.opts.ariaLabel).addClass('w-full text-sm text-left text-gray-700')
                .append($('<thead>').addClass('text-xs text-gray-600 uppercase bg-gray-50').append(this.$head))
                .append(this.$body);
        this.$info = $('<p>').addClass('text-sm text-gray-500').attr('aria-live', 'polite');
        this.$pager = $('<div>').addClass('flex flex-wrap items-center gap-1');

        var $top = $('<div>').addClass('flex flex-wrap items-center justify-between gap-3 mb-3')
                .append(this.opts.search ? this.$search : $('<span>'))
                .append(this.$size);
        var $bottom = $('<div>').addClass('flex flex-wrap items-center justify-between gap-3 mt-3')
                .append(this.$info).append(this.$pager);

        this.$host.addClass('lms-datatable').empty().append($top)
                .append($('<div>').addClass('overflow-x-auto bg-white border border-gray-200 rounded-lg').append(this.$table))
                .append($bottom);

        this.$search.on('input.lmsdt', function () {
            self.query = $.trim($(this).val()).toLowerCase();
            self.page = 0;
            self.draw();
        });
        this.$size.on('change.lmsdt', function () {
            self.pageSize = parseInt($(this).val(), 10) || self.opts.pageSize;
            self.page = 0;
            self.draw();
        });
        this.$head.on('click.lmsdt', '[data-sort]', function () {
            var i = parseInt($(this).attr('data-sort'), 10);
            self.sortDir = self.sortIndex === i ? -self.sortDir : 1;
            self.sortIndex = i;
            self.draw();
        });
        this.$pager.on('click.lmsdt', '[data-page]', function () {
            self.page = parseInt($(this).attr('data-page'), 10);
            self.draw();
        });
        this.$body.on('click.lmsdt', '[data-retry]', function () { self.reload(); });
        if (this.opts.onRowClick) {
            this.$body.on('click.lmsdt', 'tr[data-row]', function (e) {
                if ($(e.target).closest('a, button, input, select, textarea, label').length) {
                    return;
                }
                self.opts.onRowClick(self.view[parseInt($(this).attr('data-row'), 10)], $(this), e);
            });
        }
    };

    // ------------------------------------------------------------------ data

    DataTable.prototype.setData = function (rows) {
        this.rows = $.isArray(rows) ? rows : [];
        this.state = 'ready';
        this.draw();
    };

    DataTable.prototype.reload = function () {
        var self = this;
        var ajax = this.opts.ajax;
        if (!ajax) {
            return this.draw();
        }
        this.state = 'loading';
        this.draw();
        return $.ajax({url: ajax.url, method: ajax.method || 'GET', data: ajax.data, dataType: 'json'})
            .done(function (json) {
                var rows = typeof ajax.dataSrc === 'function' ? ajax.dataSrc(json) : json;
                self.setData(rows);
            })
            .fail(function () {
                self.state = 'error';
                self.draw();
            });
    };

    // ------------------------------------------------------------------ drawing

    DataTable.prototype.matches = function (row) {
        var q = this.query;
        if (!q) { return true; }
        for (var i = 0; i < this.opts.columns.length; i++) {
            var col = this.opts.columns[i];
            if (col.searchable === false) { continue; }
            var text = typeof col.searchText === 'function' ? col.searchText(row) : (isEmpty(col.key) ? '' : row[col.key]);
            if (!isEmpty(text) && String(text).toLowerCase().indexOf(q) >= 0) { return true; }
        }
        return false;
    };

    DataTable.prototype.compute = function () {
        var self = this;
        var indexed = $.map(this.rows, function (row, i) { return {row: row, i: i}; });
        indexed = $.grep(indexed, function (x) { return self.matches(x.row); });
        if (this.sortIndex >= 0) {
            var col = this.opts.columns[this.sortIndex];
            var dir = this.sortDir;
            indexed.sort(function (a, b) {
                var av = a.row[col.key], bv = b.row[col.key];
                // empty values stay last in both directions
                if (isEmpty(av) || isEmpty(bv)) { return compare(av, bv, col.type); }
                return (compare(av, bv, col.type) * dir) || (a.i - b.i); // ties keep their original order
            });
        }
        return $.map(indexed, function (x) { return x.row; });
    };

    DataTable.prototype.messageRow = function (text, withRetry) {
        var $td = $('<td>').attr('colspan', Math.max(1, this.opts.columns.length)).addClass('px-4 py-8 text-center text-gray-500').text(text);
        if (withRetry) {
            $td.append(' ').append($('<button>').attr({type: 'button', 'data-retry': '1'}).addClass('font-medium text-blue-700 hover:underline').text('Retry'));
        }
        return $('<tr>').append($td);
    };

    DataTable.prototype.draw = function () {
        var self = this;
        this.view = this.compute();
        var total = this.view.length;
        var pages = Math.max(1, Math.ceil(total / this.pageSize));
        this.page = Math.min(this.page, pages - 1);
        var start = this.page * this.pageSize;
        var slice = this.view.slice(start, start + this.pageSize);

        // header sort indicators
        this.$head.find('th').each(function (i) {
            var active = self.sortIndex === i;
            $(this).attr('aria-sort', active ? (self.sortDir === 1 ? 'ascending' : 'descending') : 'none');
            $(this).find('[data-arrow]').text(active ? (self.sortDir === 1 ? '▲' : '▼') : '↕');
        });

        // body
        this.$body.empty();
        if (this.state === 'loading') {
            this.$body.append(this.messageRow('Loading...'));
        } else if (this.state === 'error') {
            this.$body.append(this.messageRow('Could not load the data.', true));
        } else if (total === 0) {
            this.$body.append(this.messageRow(this.rows.length === 0 ? this.opts.emptyText : this.opts.noMatchText));
        } else {
            $.each(slice, function (r, row) {
                var $tr = $('<tr>').attr('data-row', r).addClass('hover:bg-gray-50 ' + (self.opts.onRowClick ? 'cursor-pointer ' : '') +
                        (typeof self.opts.rowClass === 'function' ? (self.opts.rowClass(row) || '') : ''));
                $.each(self.opts.columns, function (_, col) {
                    var value = isEmpty(col.key) ? undefined : row[col.key];
                    var out = typeof col.render === 'function' ? col.render(value, row) : value;
                    var $td = $('<td>').addClass('px-4 py-3 ' + (col.className || ''));
                    if (out && (out.jquery || out.nodeType)) {
                        $td.append(out);                       // an element built by the caller
                    } else {
                        $td.text(isEmpty(out) ? '' : String(out)); // everything else is plain text
                    }
                    $tr.append($td);
                });
                self.$body.append($tr);
            });
        }

        // footer: info + pager
        var ready = this.state === 'ready';
        this.$info.text(!ready ? '' : total === 0 ? '' :
                'Showing ' + (start + 1) + '–' + (start + slice.length) + ' of ' + total +
                (total !== this.rows.length ? ' (filtered from ' + this.rows.length + ')' : ''));
        this.drawPager(ready ? pages : 1);

        if (window.lucide && typeof window.lucide.createIcons === 'function') {
            window.lucide.createIcons();
        }
        this.$host.trigger('lmsdt:draw');
    };

    DataTable.prototype.drawPager = function (pages) {
        var self = this;
        this.$pager.empty();
        if (pages <= 1) {
            return;
        }
        function btn(label, page, opts) {
            opts = opts || {};
            var $b = $('<button>').attr({type: 'button', 'data-page': page}).text(label)
                    .addClass('px-3 py-1 text-sm border rounded-lg ' + (opts.current
                        ? 'text-white bg-blue-700 border-blue-700'
                        : 'text-gray-700 bg-white border-gray-300 hover:bg-gray-100'));
            if (opts.current) { $b.attr('aria-current', 'page'); }
            if (opts.disabled) { $b.prop('disabled', true).addClass('opacity-50 cursor-not-allowed'); }
            if (opts.aria) { $b.attr('aria-label', opts.aria); }
            return $b;
        }
        this.$pager.append(btn('Prev', self.page - 1, {disabled: self.page === 0, aria: 'Previous page'}));
        // a window of page numbers around the current page, with first/last always reachable
        var from = Math.max(0, Math.min(self.page - 2, pages - 5)), to = Math.min(pages - 1, from + 4);
        if (from > 0) {
            this.$pager.append(btn('1', 0));
            if (from > 1) { this.$pager.append($('<span>').addClass('px-1 text-gray-400').text('…')); }
        }
        for (var p = from; p <= to; p++) {
            this.$pager.append(btn(String(p + 1), p, {current: p === self.page}));
        }
        if (to < pages - 1) {
            if (to < pages - 2) { this.$pager.append($('<span>').addClass('px-1 text-gray-400').text('…')); }
            this.$pager.append(btn(String(pages), pages - 1));
        }
        this.$pager.append(btn('Next', self.page + 1, {disabled: self.page >= pages - 1, aria: 'Next page'}));
    };

    DataTable.prototype.destroy = function () {
        this.$host.off('.lmsdt').removeClass('lms-datatable').empty().removeData('lmsDataTableInstance');
    };

    // ------------------------------------------------------------------ plugin

    $.fn.lmsDataTable = function (arg, extra) {
        var result = this;
        this.each(function () {
            var $el = $(this);
            var instance = $el.data('lmsDataTableInstance');
            if (typeof arg === 'string') {
                if (!instance) { return; }
                if (arg === 'reload') { instance.reload(); }
                else if (arg === 'setData') { instance.setData(extra); }
                else if (arg === 'getData') { result = instance.rows; return false; }
                else if (arg === 'destroy') { instance.destroy(); }
            } else if (!instance) {
                $el.data('lmsDataTableInstance', new DataTable($el, arg));
            }
        });
        return result;
    };
})(jQuery);
