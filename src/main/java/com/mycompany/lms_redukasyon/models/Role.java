package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;

/**
 * A role a {@link User} can hold (ADMIN, TEACHER, STUDENT, or one an admin created).
 * The default roles are listed in {@link UserType} and are seeded at startup.
 * What a role may do is its set of {@link Permission}s, changed on the Roles page.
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

    /**
     * Built-in role (ADMIN, TEACHER, STUDENT): cannot be renamed or deleted. The explicit column
     * definition has a default so the column can be added to a table that already has rows.
     */
    @Column(name = "system_role", nullable = false, columnDefinition = "BOOLEAN NOT NULL DEFAULT FALSE")
    private boolean systemRole;

    /** Loaded together with the role: every request checks permissions, so it is always needed. */
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "role_permissions",
            joinColumns = @JoinColumn(name = "role_id"),
            inverseJoinColumns = @JoinColumn(name = "permission_id"))
    private Set<Permission> permissions = new HashSet<>();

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

    public boolean isSystemRole() {
        return systemRole;
    }

    public void setSystemRole(boolean systemRole) {
        this.systemRole = systemRole;
    }

    public Set<Permission> getPermissions() {
        return permissions;
    }

    /** True if this role holds the permission (by code, so copies loaded in different sessions still match). */
    public boolean hasPermission(PermissionType type) {
        return hasPermissionCode(type.name());
    }

    public boolean hasPermissionCode(String code) {
        for (Permission p : permissions) {
            if (p.getCode().equals(code)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return "Role{id=" + getId() + ", name=" + name + "}";
    }
}
