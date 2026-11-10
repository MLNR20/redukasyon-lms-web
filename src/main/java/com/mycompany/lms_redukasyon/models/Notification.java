package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * A message for one user ("Tina assigned you a course"). Delivered live over the WebSocket hub
 * when the user is online and always kept here so it is there at the next login.
 * Soft delete (see {@link BaseEntity}) means "dismissed". Text is plain text, never HTML.
 */
@Entity
@Table(name = "notifications")
public class Notification extends BaseEntity {

    public static final int MAX_TITLE = 200;
    public static final int MAX_MESSAGE = 1000;
    public static final int MAX_LINK = 255;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User recipient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationType type = NotificationType.INFO;

    @Column(nullable = false, length = MAX_TITLE)
    private String title;

    @Column(nullable = false, length = MAX_MESSAGE)
    private String message;

    /** Optional place to go when clicked: a relative path inside the app, e.g. {@code course.html?id=3}. */
    @Column(length = MAX_LINK)
    private String link;

    /** Whether the recipient has read it (column {@code is_read}; named "seen" because READ is awkward in SQL). */
    @Column(name = "is_read", nullable = false)
    private boolean seen = false;

    @Column(name = "read_at")
    private LocalDateTime readAt;

    // No-arg constructor required by JPA
    public Notification() {
    }

    public Notification(User recipient, NotificationType type, String title, String message, String link) {
        this.recipient = recipient;
        this.type = type == null ? NotificationType.INFO : type;
        this.title = title;
        this.message = message;
        this.link = link;
    }

    public User getRecipient() {
        return recipient;
    }

    public NotificationType getType() {
        return type;
    }

    public String getTitle() {
        return title;
    }

    public String getMessage() {
        return message;
    }

    public String getLink() {
        return link;
    }

    public boolean isRead() {
        return seen;
    }

    public LocalDateTime getReadAt() {
        return readAt;
    }

    @Override
    public String toString() {
        return "Notification{id=" + getId() + ", type=" + type + ", read=" + seen + "}";
    }
}
