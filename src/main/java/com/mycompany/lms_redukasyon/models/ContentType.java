package com.mycompany.lms_redukasyon.models;

/** What a {@link ModuleContent} item holds. */
public enum ContentType {
    /** Rich text lesson; the HTML is in {@code body}. */
    TEXT,
    /** A video; {@code url} points at it. */
    VIDEO,
    /** A link to an outside resource; {@code url} points at it. */
    LINK,
    /** An uploaded picture. The file lives in the image storage container; see {@code imageKey}. */
    IMAGE
}
