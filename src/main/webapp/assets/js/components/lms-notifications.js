/**
 * Notification bell with live updates (jQuery + Tailwind + Lucide).
 *
 *   <div data-lms-notifications class="relative"></div>      (auto-initialised on page load)
 *   $('#bell').lmsNotifications({maxItems: 10});             (or by hand)
 *
 * How it stays live (the SignalR idea):
 *   1. POST api/notifications/negotiate  -> one-time ticket
 *   2. open WebSocket  ws(s)://<host><app>/ws/notifications?ticket=...
 *   3. server pushes {"type":"notification"|"unread"|"ready"|"pong"}
 *   If the socket cannot be opened (proxy, firewall, server down) it falls back to polling
 *   api/notifications every 30 s and keeps retrying the socket in the background.
 *   Reconnects use exponential back-off (1 s ... 30 s).
 *
 * Events on `document` (use them to refresh other parts of the page):
 *   lms:notification   (event, notification)   a new one arrived live
 *   lms:unread         (event, unreadCount)    the unread count changed
 *
 * All text is inserted with .text(); links are only followed when they are relative in-app paths.
 * Requires jQuery; icons need Lucide (window.lucide); styling needs Tailwind CSS.
 * The page must be signed in (cookie session) or the calls get 401 and the bell stays quiet.
 */
(function ($) {
    'use strict';

    var POLL_MS = 30000;
    var PING_MS = 4 * 60 * 1000;
    var FALLBACK_AFTER_FAILURES = 3;
    var MAX_BACKOFF_MS = 30000;
    var TOAST_MS = 6000;

    var TYPE_ICON = {INFO: 'info', COURSE: 'book-open', USER: 'user-plus', SYSTEM: 'settings', AWARD: 'award'};

    // Relative in-app paths only (no scheme, no //host).
    function safeLink(link) {
        return typeof link === 'string' && /^[A-Za-z0-9_][A-Za-z0-9_.\/?=&%#-]*$/.test(link) ? link : null;
    }

    function timeAgo(iso) {
        var then = Date.parse(iso);
        if (isNaN(then)) {
            return '';
        }
        var s = Math.max(0, Math.round((Date.now() - then) / 1000));
        if (s < 60) { return 'just now'; }
        if (s < 3600) { return Math.floor(s / 60) + ' min ago'; }
        if (s < 86400) { return Math.floor(s / 3600) + ' h ago'; }
        return Math.floor(s / 86400) + ' d ago';
    }

    function refreshIcons() {
        if (window.lucide && typeof window.lucide.createIcons === 'function') {
            window.lucide.createIcons();
        }
    }

    function Bell($host, options) {
        this.$host = $host;
        this.options = $.extend({maxItems: 10, allHref: 'notifications.html'}, options);
        this.items = [];
        this.unread = 0;
        this.socket = null;
        this.failures = 0;
        this.backoff = 1000;
        this.pollTimer = null;
        this.pingTimer = null;
        this.retryTimer = null;
        this.mode = 'offline';
        this.stopped = false;
        this.render();
        this.load();
        this.connect();
    }

    // ------------------------------------------------------------------ UI

    Bell.prototype.render = function () {
        var self = this;
        this.$button = $('<button>').attr({type: 'button', 'aria-haspopup': 'true', 'aria-expanded': 'false'})
                .addClass('relative p-2 text-gray-600 rounded-lg hover:bg-gray-100 focus:outline-none focus:ring-2 focus:ring-gray-200')
                .append($('<span>').addClass('sr-only').text('Notifications'))
                .append($('<i>').attr('data-lucide', 'bell').addClass('w-5 h-5'));
        this.$badge = $('<span>').addClass('hidden absolute top-0 right-0 min-w-[1.1rem] px-1 text-[10px] leading-[1.1rem] font-semibold text-center text-white bg-red-600 rounded-full');
        this.$status = $('<span>').addClass('absolute bottom-1 right-1 w-2 h-2 rounded-full bg-gray-300').attr('title', 'Offline');
        this.$button.append(this.$badge).append(this.$status);

        this.$list = $('<ul>').addClass('overflow-y-auto divide-y divide-gray-100 max-h-96');
        this.$empty = $('<p>').addClass('px-4 py-6 text-sm text-center text-gray-500').text('No notifications yet.');
        this.$markAll = $('<button>').attr('type', 'button').addClass('text-xs font-medium text-blue-700 hover:underline').text('Mark all read');
        this.$panel = $('<div>').addClass('hidden absolute right-0 z-50 mt-2 bg-white border border-gray-200 rounded-lg shadow-lg w-80 max-w-[calc(100vw-2rem)]')
                .append($('<div>').addClass('flex items-center justify-between px-4 py-2 border-b border-gray-100')
                        .append($('<span>').addClass('text-sm font-semibold text-gray-900').text('Notifications'))
                        .append(this.$markAll))
                .append(this.$list).append(this.$empty)
                .append($('<a>').attr('href', this.options.allHref)
                        .addClass('block px-4 py-2 text-sm font-medium text-center text-blue-700 border-t border-gray-100 hover:bg-gray-50').text('View all'));
        this.$toasts = $('<div>').addClass('fixed z-50 flex flex-col gap-2 bottom-4 right-4 w-80 max-w-[calc(100vw-2rem)]').attr('aria-live', 'polite');

        this.$host.empty().append(this.$button).append(this.$panel);
        $('body').append(this.$toasts);

        this.$button.on('click', function (e) {
            e.stopPropagation();
            var open = self.$panel.hasClass('hidden');
            self.$panel.toggleClass('hidden', !open);
            self.$button.attr('aria-expanded', String(open));
            if (open) {
                self.load();
            }
        });
        $(document).on('click.lmsNotifications', function (e) {
            if (!$.contains(self.$host[0], e.target)) {
                self.$panel.addClass('hidden');
                self.$button.attr('aria-expanded', 'false');
            }
        });
        this.$markAll.on('click', function () { self.markAllRead(); });
        this.$list.on('click', '[data-open]', function () { self.open($(this).attr('data-open')); });
        this.$list.on('click', '[data-dismiss]', function (e) { e.stopPropagation(); self.dismiss($(this).attr('data-dismiss')); });
        refreshIcons();
    };

    Bell.prototype.paint = function () {
        var self = this;
        this.$badge.text(this.unread > 99 ? '99+' : String(this.unread)).toggleClass('hidden', this.unread === 0);
        this.$list.empty();
        $.each(this.items.slice(0, this.options.maxItems), function (_, n) {
            var icon = TYPE_ICON[n.type] || TYPE_ICON.INFO;
            var $row = $('<li>').addClass('flex items-start gap-3 px-4 py-3 ' + (n.read ? '' : 'bg-blue-50'))
                    .append($('<i>').attr('data-lucide', icon).addClass('w-4 h-4 mt-1 text-gray-500 shrink-0'))
                    .append($('<button>').attr({type: 'button', 'data-open': n.id}).addClass('flex-1 min-w-0 text-left')
                            .append($('<span>').addClass('block text-sm ' + (n.read ? 'text-gray-700' : 'font-semibold text-gray-900')).text(n.title))
                            .append($('<span>').addClass('block text-xs text-gray-600 break-words').text(n.message))
                            .append($('<span>').addClass('block mt-0.5 text-[11px] text-gray-400').text(timeAgo(n.dateCreated))))
                    .append($('<button>').attr({type: 'button', 'data-dismiss': n.id, 'aria-label': 'Dismiss'})
                            .addClass('p-1 text-gray-400 rounded hover:text-gray-700 hover:bg-gray-100')
                            .append($('<i>').attr('data-lucide', 'x').addClass('w-3.5 h-3.5')));
            self.$list.append($row);
        });
        this.$empty.toggleClass('hidden', this.items.length > 0);
        this.$markAll.toggleClass('hidden', this.unread === 0);
        refreshIcons();
    };

    Bell.prototype.setUnread = function (n) {
        if (n !== this.unread) {
            this.unread = n;
            $(document).trigger('lms:unread', [n]);
        }
        this.paint();
    };

    Bell.prototype.toast = function (n) {
        var $t = $('<div>').attr('role', 'status')
                .addClass('px-4 py-3 bg-white border border-gray-200 rounded-lg shadow-lg')
                .append($('<p>').addClass('text-sm font-semibold text-gray-900').text(n.title))
                .append($('<p>').addClass('text-xs text-gray-600 break-words').text(n.message));
        this.$toasts.append($t);
        window.setTimeout(function () { $t.fadeOut(300, function () { $t.remove(); }); }, TOAST_MS);
    };

    // ------------------------------------------------------------------ data (HTTP)

    Bell.prototype.load = function () {
        var self = this;
        return $.ajax({url: 'api/notifications?limit=' + this.options.maxItems, dataType: 'json'})
            .done(function (data) {
                self.items = data.notifications;
                self.setUnread(data.unread);
            });
    };

    Bell.prototype.markAllRead = function () {
        var self = this;
        $.ajax({url: 'api/notifications', method: 'POST', data: {action: 'readAll'}, dataType: 'json'})
            .done(function () { self.load(); });
    };

    Bell.prototype.open = function (id) {
        var self = this;
        var item = $.grep(this.items, function (n) { return String(n.id) === String(id); })[0];
        if (!item) {
            return;
        }
        var go = function () {
            var link = safeLink(item.link);
            if (link) {
                window.location.href = link;
            } else {
                self.load();
            }
        };
        if (item.read) {
            go();
        } else {
            $.ajax({url: 'api/notifications', method: 'POST', data: {action: 'read', id: id}}).always(go);
        }
    };

    Bell.prototype.dismiss = function (id) {
        var self = this;
        $.ajax({url: 'api/notifications?id=' + encodeURIComponent(id), method: 'DELETE'}).always(function () { self.load(); });
    };

    // ------------------------------------------------------------------ live connection (WebSocket + polling fallback)

    Bell.prototype.setMode = function (mode) {
        this.mode = mode;
        var look = {live: ['bg-green-500', 'Live'], polling: ['bg-amber-500', 'Polling every 30 s'], offline: ['bg-gray-300', 'Offline']}[mode];
        this.$status.attr('class', 'absolute bottom-1 right-1 w-2 h-2 rounded-full ' + look[0]).attr('title', look[1]);
    };

    Bell.prototype.connect = function () {
        var self = this;
        if (this.stopped || !('WebSocket' in window)) {
            this.startPolling();
            return;
        }
        $.ajax({url: 'api/notifications/negotiate', method: 'POST', dataType: 'json'})
            .done(function (res) { self.openSocket(res.ticket); })
            .fail(function (xhr) {
                if (xhr.status === 401) { // signed out: nothing to connect to
                    self.stop();
                    return;
                }
                self.connectionFailed();
            });
    };

    Bell.prototype.openSocket = function (ticket) {
        var self = this;
        var base = window.location.pathname.replace(/[^\/]*$/, '');
        var url = (window.location.protocol === 'https:' ? 'wss://' : 'ws://') + window.location.host + base +
                'ws/notifications?ticket=' + encodeURIComponent(ticket);
        var worked = false; // true once the server said "ready"; a socket that is opened and then refused does not count
        var ws;
        try {
            ws = new window.WebSocket(url);
        } catch (e) {
            this.connectionFailed();
            return;
        }
        this.socket = ws;

        ws.onmessage = function (event) {
            var msg;
            try { msg = JSON.parse(event.data); } catch (e) { return; }
            if (msg.type === 'ready') {
                worked = true;
            }
            self.onMessage(msg);
        };
        ws.onclose = function () {
            window.clearInterval(self.pingTimer);
            if (self.socket === ws) {
                self.socket = null;
            }
            if (!self.stopped) {
                if (worked) { // it worked, then dropped: reconnect quickly
                    self.failures = 0;
                    self.backoff = 1000;
                    self.setMode('offline');
                    self.scheduleReconnect();
                } else {
                    self.connectionFailed();
                }
            }
        };
    };

    Bell.prototype.onMessage = function (msg) {
        if (msg.type === 'ready') {
            this.failures = 0;
            this.backoff = 1000;
            this.stopPolling();
            this.setMode('live');
            window.clearInterval(this.pingTimer);
            var ws = this.socket;
            this.pingTimer = window.setInterval(function () {
                if (ws && ws.readyState === 1) { ws.send('{"action":"ping"}'); }
            }, PING_MS);
            this.load(); // catch up on anything missed while offline
        } else if (msg.type === 'notification') {
            this.items.unshift(msg.notification);
            this.setUnread(msg.unread);
            this.toast(msg.notification);
            $(document).trigger('lms:notification', [msg.notification]);
        } else if (msg.type === 'unread') {
            this.setUnread(msg.unread);
            this.load(); // another tab read/dismissed something
        }
    };

    Bell.prototype.connectionFailed = function () {
        this.failures += 1;
        if (this.failures >= FALLBACK_AFTER_FAILURES) {
            this.startPolling();
        } else {
            this.setMode('offline');
        }
        this.scheduleReconnect();
    };

    Bell.prototype.scheduleReconnect = function () {
        var self = this;
        window.clearTimeout(this.retryTimer);
        var wait = this.mode === 'polling' ? 60000 : this.backoff; // while polling, try the socket again every minute
        this.backoff = Math.min(this.backoff * 2, MAX_BACKOFF_MS);
        this.retryTimer = window.setTimeout(function () { self.connect(); }, wait);
    };

    Bell.prototype.startPolling = function () {
        var self = this;
        if (this.pollTimer) {
            return;
        }
        this.setMode('polling');
        this.pollTimer = window.setInterval(function () { self.load(); }, POLL_MS);
    };

    Bell.prototype.stopPolling = function () {
        window.clearInterval(this.pollTimer);
        this.pollTimer = null;
    };

    Bell.prototype.stop = function () {
        this.stopped = true;
        this.stopPolling();
        window.clearInterval(this.pingTimer);
        window.clearTimeout(this.retryTimer);
        if (this.socket) {
            this.socket.close();
        }
        this.setMode('offline');
    };

    // ------------------------------------------------------------------ plugin

    $.fn.lmsNotifications = function (options) {
        return this.each(function () {
            var $el = $(this);
            if (!$el.data('lmsNotificationsBell')) {
                $el.data('lmsNotificationsBell', new Bell($el, options));
            }
        });
    };

    $(function () {
        $('[data-lms-notifications]').lmsNotifications();
    });
})(jQuery);
