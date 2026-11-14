package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * One thing a {@link Role} may be allowed to do. The catalogue is {@link PermissionType}; rows are
 * created at startup and are never edited through the API, only granted to or taken from roles.
 */
@Entity
@Table(name = "permissions")
public class Permission extends BaseEntity {

    /** The {@link PermissionType} name, e.g. {@code COURSE_CREATE}. */
    @Column(nullable = false, unique = true, length = 60)
    private String code;

    @Column(length = 255)
    private String description;

    @Column(name = "group_name", nullable = false, length = 60)
    private String groupName;

    /** Privileged permissions can never be held by a role people can pick when registering. */
    @Column(nullable = false)
    private boolean privileged;

    public Permission() {
    }

    public Permission(PermissionType type) {
        this.code = type.name();
        this.description = type.getDescription();
        this.groupName = type.getGroup();
        this.privileged = type.isPrivileged();
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }

    public String getGroupName() {
        return groupName;
    }

    public boolean isPrivileged() {
        return privileged;
    }

    @Override
    public String toString() {
        return "Permission{" + code + "}";
    }
}
