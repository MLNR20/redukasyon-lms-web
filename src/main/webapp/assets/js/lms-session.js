/**
 * Shared page setup for signed-in pages (jQuery).
 *
 *   LMS.init().done(function (me) { ... });
 *
 * Loads /api/me, fills the navbar user menu, gives <lms-sidebar id="sidebar"> its
 * items and the user's role, and returns a promise for `me`. A 401 sends the
 * browser to the login page. Expects <lms-navbar id="navbar"> and
 * <lms-sidebar id="sidebar"> on the page (both optional).
 *
 *   LMS.canManage(me)  true for ADMIN and TEACHER (UI only - the server enforces it)
 *   LMS.isAdmin(me)
 *   LMS.param('id')    a query-string value, or null
 */
window.LMS = (function ($) {
    'use strict';

    var SIDEBAR_ITEMS = [
        {label: 'Dashboard', href: 'dashboard.html', icon: 'layout-dashboard'},
        {label: 'Courses', href: 'courses.html', icon: 'book-open'},
        {label: 'Notifications', href: 'notifications.html', icon: 'bell'},
        {label: 'Students', href: '#', icon: 'graduation-cap', roles: ['ADMIN', 'TEACHER']},
        {section: 'Administration', roles: ['ADMIN']},
        {label: 'Users', href: '#', icon: 'users', roles: ['ADMIN']},
        {label: 'Roles', href: '#', icon: 'shield-check', roles: ['ADMIN']},
        {label: 'Audit logs', href: 'audit-logs.html', icon: 'scroll-text', roles: ['ADMIN']},
        {label: 'Recycle bin', href: '#', icon: 'trash-2', roles: ['ADMIN']}
    ];

    function init() {
        return $.ajax({url: 'api/me', dataType: 'json'}).then(function (me) {
            var role = me.role.charAt(0) + me.role.slice(1).toLowerCase();
            $('#navbar')
                .attr('user-name', me.firstName + ' ' + me.lastName)
                .attr('user-email', role + ' · @' + me.username);
            $('#sidebar')
                .attr('items', JSON.stringify(SIDEBAR_ITEMS))
                .attr('user-role', me.role);
            return me;
        }, function (xhr) {
            if (xhr.status === 401) {
                window.location.href = 'login.html';
            }
            return $.Deferred().reject(xhr).promise();
        });
    }

    function isAdmin(me) {
        return me.role === 'ADMIN';
    }

    function canManage(me) {
        return me.role === 'ADMIN' || me.role === 'TEACHER';
    }

    function param(name) {
        return new URLSearchParams(window.location.search).get(name);
    }

    /** Error text from a failed $.ajax call. */
    function errorMessage(xhr, fallback) {
        return (xhr.responseJSON && xhr.responseJSON.error) || fallback || 'Something went wrong. Please try again.';
    }

    return {init: init, isAdmin: isAdmin, canManage: canManage, param: param, errorMessage: errorMessage};
})(jQuery);
