package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * The cover image of a {@link Course}. Kept in its own table, not on the course, so listing courses never
 * loads image bytes. Replacing the image updates this row; removing it soft-deletes the row.
 */
@Entity
@Table(name = "course_covers")
public class CourseCover extends BaseEntity {

    @OneToOne(optional = false)
    @JoinColumn(name = "course_id", nullable = false, unique = true)
    private Course course;

    /** Sniffed from the file's first bytes (image/png, image/jpeg, image/gif or image/webp), never taken from the client. */
    @Column(name = "content_type", nullable = false, length = 50)
    private String contentType;

    @Lob
    @Column(nullable = false, columnDefinition = "VARBINARY(MAX)")
    private byte[] data;

    public CourseCover() {
    }

    public CourseCover(Course course, String contentType, byte[] data) {
        this.course = course;
        this.contentType = contentType;
        this.data = data;
    }

    public Course getCourse() {
        return course;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public byte[] getData() {
        return data;
    }

    public void setData(byte[] data) {
        this.data = data;
    }
}
