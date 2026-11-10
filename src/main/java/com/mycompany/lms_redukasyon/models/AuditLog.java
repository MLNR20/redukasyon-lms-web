package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * One line of the audit trail: who did what, from where, and how it ended. Written by
 * {@code AuditFilter} for every state-changing request and every sign-in attempt.
 *
 * <p>Append-only: there are no setters and every column is {@code updatable = false}. The time of the
 * event is {@link #getDateCreated()}. The user is kept as a plain id plus a username snapshot (not a
 * foreign key) so the trail stays readable after a user is renamed or deleted.
 * No request bodies, passwords or tokens are ever stored.
 */
@Entity
@Table(name = "audit_logs")
public class AuditLog extends BaseEntity {

    public static final int MAX_USERNAME = 100;
    public static final int MAX_METHOD = 10;
    public static final int MAX_PATH = 255;
    public static final int MAX_QUERY = 500;
    public static final int MAX_RESOURCE_ID = 50;
    public static final int MAX_IP = 45; // longest textual IPv6
    public static final int MAX_USER_AGENT = 255;

    /** Id of the signed-in user, or null for anonymous requests (failed logins, rejected calls). */
    @Column(name = "user_id", updatable = false)
    private Long userId;

    /** Username of the signed-in user; for an anonymous sign-in attempt, the name that was tried. */
    @Column(length = MAX_USERNAME, updatable = false)
    private String username;

    /** Role name of the signed-in user at the time (e.g. ADMIN), or null. */
    @Column(name = "user_role", length = 30, updatable = false)
    private String userRole;

    @Column(nullable = false, length = MAX_METHOD, updatable = false)
    private String method;

    /** Request path inside the app, e.g. {@code /api/courses}. */
    @Column(nullable = false, length = MAX_PATH, updatable = false)
    private String path;

    /** Query string with secrets blanked out, or null. */
    @Column(name = "query_string", length = MAX_QUERY, updatable = false)
    private String queryString;

    /** The {@code id} parameter (query or form), i.e. which record was touched, or null. */
    @Column(name = "resource_id", length = MAX_RESOURCE_ID, updatable = false)
    private String resourceId;

    /** HTTP status the request ended with (500 if it threw). */
    @Column(name = "status_code", nullable = false, updatable = false)
    private int statusCode;

    @Column(name = "duration_ms", nullable = false, updatable = false)
    private long durationMs;

    @Column(name = "ip_address", length = MAX_IP, updatable = false)
    private String ipAddress;

    @Column(name = "user_agent", length = MAX_USER_AGENT, updatable = false)
    private String userAgent;

    // No-arg constructor required by JPA
    public AuditLog() {
    }

    public AuditLog(Long userId, String username, String userRole, String method, String path,
                    String queryString, String resourceId, int statusCode, long durationMs,
                    String ipAddress, String userAgent) {
        this.userId = userId;
        this.username = cut(username, MAX_USERNAME);
        this.userRole = cut(userRole, 30);
        this.method = cut(method, MAX_METHOD);
        this.path = cut(path, MAX_PATH);
        this.queryString = cut(queryString, MAX_QUERY);
        this.resourceId = cut(resourceId, MAX_RESOURCE_ID);
        this.statusCode = statusCode;
        this.durationMs = durationMs;
        this.ipAddress = cut(ipAddress, MAX_IP);
        this.userAgent = cut(userAgent, MAX_USER_AGENT);
    }

    /** Shortens a value so it always fits its column (an over-long header must not lose the log line). */
    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    public Long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getUserRole() {
        return userRole;
    }

    public String getMethod() {
        return method;
    }

    public String getPath() {
        return path;
    }

    public String getQueryString() {
        return queryString;
    }

    public String getResourceId() {
        return resourceId;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public String getUserAgent() {
        return userAgent;
    }

    @Override
    public String toString() {
        return "AuditLog{id=" + getId() + ", user=" + username + ", " + method + " " + path
                + " -> " + statusCode + "}";
    }
}
