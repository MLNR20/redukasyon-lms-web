package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A role a {@link User} can hold (ADMIN, TEACHER, STUDENT, ...).
 * The default roles are listed in {@link UserType} and are seeded at startup.
 */
@Entity
@Table(name = "roles")
public class Role extends BaseEntity {

    /** Upper-case identifier, e.g. {@code TEACHER}. */
    @Column(nullable = false, unique = true, length = 50)
    private String name;

    @Column(length = 255)
    private String description;

    /**
     * Whether people may pick this role for themselves on the public
     * registration form. Must be false for privileged roles such as ADMIN.
     */
    @Column(name = "self_registrable", nullable = false)
    private boolean selfRegistrable;

    // No-arg constructor required by JPA
    public Role() {
    }

    public Role(String name, String description, boolean selfRegistrable) {
        this.name = name;
        this.description = description;
        this.selfRegistrable = selfRegistrable;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isSelfRegistrable() {
        return selfRegistrable;
    }

    public void setSelfRegistrable(boolean selfRegistrable) {
        this.selfRegistrable = selfRegistrable;
    }

    @Override
    public String toString() {
        return "Role{id=" + getId() + ", name=" + name + "}";
    }
}
