package com.mycompany.lms_redukasyon.models;

/**
 * Every permission the LMS knows about. Each constant is seeded as a {@link Permission} row at startup
 * (see {@code RoleSeeder}); roles are then granted permissions in the database, so an admin can change
 * what a role may do from the Roles page without touching code.
 *
 * <p>{@code privileged} permissions expose other people's data or administer the system. The server
 * refuses to give them to a role that people can pick for themselves when registering, so nobody can
 * sign up into them.
 *
 * <p>{@code defaultRoles} are the built-in roles that receive the permission the first time it is
 * seeded. Later changes made on the Roles page are never overwritten. ADMIN always holds everything.
 */
public enum PermissionType {
    COURSE_CREATE("Courses", "Create courses and edit or delete your own", false, "TEACHER"),
    COURSE_VIEW_ALL("Courses", "See every course, including other people's drafts", true),
    COURSE_MANAGE_ANY("Courses", "Edit, delete and reassign any course", true),
    PROGRESS_VIEW_ALL("Progress", "See every student's progress and XP", true),
    AWARD_GRANT("Awards", "Grant manual awards to students", true),
    AWARD_MANAGE("Awards", "Create, edit and retire awards", true),
    GOAL_MANAGE("Goals", "Create, edit, activate and delete goals", true),
    USER_VIEW("Users", "See the list of users", true),
    USER_ASSIGN_ROLE("Users", "Change which role a user has", true),
    ROLE_VIEW("Roles", "See roles and their permissions", true),
    ROLE_MANAGE("Roles", "Create roles and change their permissions", true),
    AUDIT_VIEW("Administration", "Read the audit log", true),
    STATS_VIEW("Administration", "See head-counts on the dashboard", true);

    private final String group;
    private final String description;
    private final boolean privileged;
    private final String[] defaultRoles;

    PermissionType(String group, String description, boolean privileged, String... defaultRoles) {
        this.group = group;
        this.description = description;
        this.privileged = privileged;
        this.defaultRoles = defaultRoles;
    }

    public String getGroup() {
        return group;
    }

    public String getDescription() {
        return description;
    }

    public boolean isPrivileged() {
        return privileged;
    }

    /** Built-in role names (besides ADMIN, which holds everything) that get this permission when first seeded. */
    public String[] getDefaultRoles() {
        return defaultRoles.clone();
    }
}
