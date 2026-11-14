package com.mycompany.lms_redukasyon.models;

/** What a {@link Notification} is about; the UI uses it to pick an icon/colour. Stored by name. */
public enum NotificationType {
    /** General information. */
    INFO,
    /** Something about a course or module. */
    COURSE,
    /** Something about a user account (e.g. a new registration). */
    USER,
    /** Platform / administrative messages. */
    SYSTEM,
    /** An award was earned or granted. */
    AWARD
}
