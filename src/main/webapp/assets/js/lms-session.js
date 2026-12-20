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
 *   LMS.can(me, 'ROLE_VIEW')  true if the user's role holds that permission (UI only - the server enforces it)
 *   LMS.canManage(me)  true if the user may create courses (COURSE_CREATE)
 *   LMS.isAdmin(me)
 *   LMS.param('id')    a query-string value, or null
 */
window.LMS = (function ($) {
    'use strict';

    // "permissions" entries show when the user's role holds one of the codes (UI only; the server enforces).
    var SIDEBAR_ITEMS = [
        {label: 'Dashboard', href: 'dashboard.html', icon: 'layout-dashboard'},
        {label: 'Courses', href: 'courses.html', icon: 'book-open'},
        {label: 'Progress', href: 'progression.html', icon: 'trending-up'},
        {label: 'Awards', href: 'awards.html', icon: 'award'},
        {label: 'Goals', href: 'goals.html', icon: 'target'},
        {label: 'Notifications', href: 'notifications.html', icon: 'bell'},
        {section: 'Administration', permissions: ['USER_VIEW', 'ROLE_VIEW', 'AUDIT_VIEW']},
        {label: 'Users', href: 'users.html', icon: 'users', permissions: ['USER_VIEW']},
        {label: 'Roles & permissions', href: 'roles.html', icon: 'shield-check', permissions: ['ROLE_VIEW']},
        {label: 'Audit logs', href: 'audit-logs.html', icon: 'scroll-text', permissions: ['AUDIT_VIEW']},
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
                .attr('user-permissions', JSON.stringify(me.permissions || []))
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

    /** True if the signed-in user holds the permission (UI only - the server enforces it). */
    function can(me, permission) {
        return !!me && $.inArray(permission, me.permissions || []) >= 0;
    }

    /** Who may create and edit courses: anyone whose role holds COURSE_CREATE (teachers and admins by default). */
    function canManage(me) {
        return can(me, 'COURSE_CREATE');
    }

    function param(name) {
        return new URLSearchParams(window.location.search).get(name);
    }

    /** Error text from a failed $.ajax call. */
    function errorMessage(xhr, fallback) {
        return (xhr.responseJSON && xhr.responseJSON.error) || fallback || 'Something went wrong. Please try again.';
    }

    return {init: init, isAdmin: isAdmin, can: can, canManage: canManage, param: param, errorMessage: errorMessage};
})(jQuery);
