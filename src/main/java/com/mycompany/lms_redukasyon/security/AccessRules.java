package com.mycompany.lms_redukasyon.security;

import com.mycompany.lms_redukasyon.models.Course;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserType;

/** What a signed-in user is allowed to do. Used by the services and the servlets. */
public final class AccessRules {

    private AccessRules() {
    }

    public static boolean isAdmin(User user) {
        return UserType.ADMIN.name().equals(user.getRole().getName());
    }

    /**
     * Whether the user's role holds the permission. ADMIN always does: the built-in admin role cannot be
     * edited, so an admin can never lock themselves out. Checked against the database on every request
     * (the role and its permissions are loaded with the user), so changes apply immediately.
     */
    public static boolean can(User user, PermissionType permission) {
        return user != null && (isAdmin(user) || user.getRole().hasPermission(permission));
    }

    /** Everybody who may create courses (and so edit their own): teachers, admins and any role granted COURSE_CREATE. */
    public static boolean isManager(User user) {
        return can(user, PermissionType.COURSE_CREATE);
    }

    /** Whether a user may see a course: those who may see every course, everyone else published ones, owners their own. */
    public static boolean canView(User user, Course course) {
        return can(user, PermissionType.COURSE_VIEW_ALL) || course.isPublished() || course.isOwnedBy(user);
    }

    /** Whether a user may edit or delete a course: those who manage any course, course creators only their own. */
    public static boolean canEdit(User user, Course course) {
        return can(user, PermissionType.COURSE_MANAGE_ANY)
                || (user.getRole().hasPermission(PermissionType.COURSE_CREATE) && course.isOwnedBy(user));
    }
}
