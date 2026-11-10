package com.mycompany.lms_redukasyon.models;

/**
 * The built-in roles of the LMS. Each constant is seeded as a {@link Role} row
 * at startup (see {@code RoleSeeder}); the role table is the source of truth
 * at runtime, this enum just names the defaults.
 */
public enum UserType {
    ADMIN("Full access to the LMS", false),
    TEACHER("Creates and manages courses", true),
    STUDENT("Enrols in and takes courses", true);

    private final String description;
    private final boolean selfRegistrable;

    UserType(String description, boolean selfRegistrable) {
        this.description = description;
        this.selfRegistrable = selfRegistrable;
    }

    public String getDescription() {
        return description;
    }

    /** True if people may choose this role themselves when registering. */
    public boolean isSelfRegistrable() {
        return selfRegistrable;
    }
}
