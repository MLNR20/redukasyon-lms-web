package com.mycompany.lms_redukasyon.models;

/**
 * Where a {@link Course} is in its life. Independent of {@link Course#isPublished()}:
 * status is the lifecycle, "published" is whether students can see it.
 * Stored by name, so adding constants later is safe.
 */
public enum CourseStatus {
    /** Being written; not ready to run. */
    DRAFT,
    /** Running and open for use. */
    ACTIVE,
    /** Finished or retired; kept for records. */
    ARCHIVED
}
