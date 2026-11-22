package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import java.time.LocalDateTime;

/**
 * Base class for all entities. Provides the primary key, keeps
 * {@code dateCreated} / {@code dateUpdated} up to date automatically, and
 * carries the soft-delete flag.
 * Not a table of its own: its columns are inherited by each subclass's table.
 *
 * <p>Soft delete: rows are never removed, they are flagged with
 * {@code deleted = true}. Use {@code GenericRepository.softDelete(..)} /
 * {@code restore(..)} rather than calling {@link #markDeleted()} directly.
 */
@MappedSuperclass
public abstract class BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY) // auto-increment column (IDENTITY / SERIAL)
    private Long id;

    @Column(name = "date_created", nullable = false, updatable = false)
    private LocalDateTime dateCreated;

    @Column(name = "date_updated", nullable = false)
    private LocalDateTime dateUpdated;

    @Column(name = "deleted", nullable = false)
    private boolean deleted = false;

    @Column(name = "date_deleted")
    private LocalDateTime dateDeleted;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.dateCreated = now;
        this.dateUpdated = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.dateUpdated = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDateTime getDateCreated() {
        return dateCreated;
    }

    public LocalDateTime getDateUpdated() {
        return dateUpdated;
    }

    public boolean isDeleted() {
        return deleted;
    }

    public LocalDateTime getDateDeleted() {
        return dateDeleted;
    }

    /** Flags this entity as soft-deleted. Normally called by the repository. */
    public void markDeleted() {
        this.deleted = true;
        this.dateDeleted = LocalDateTime.now();
    }

    /** Clears the soft-delete flag. Normally called by the repository. */
    public void markRestored() {
        this.deleted = false;
        this.dateDeleted = null;
    }
}
