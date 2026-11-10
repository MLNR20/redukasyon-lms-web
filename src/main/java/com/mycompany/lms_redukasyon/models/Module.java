package com.mycompany.lms_redukasyon.models;

import com.mycompany.lms_redukasyon.security.HtmlSanitizer;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One section of a {@link Course} (e.g. "Week 1: Getting started").
 * Many modules belong to one course; this side owns the foreign key ({@code course_id}).
 */
@Entity
@Table(name = "modules")
public class Module extends BaseEntity {

    @ManyToOne(optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(nullable = false, length = 200)
    private String title;

    /** Rich text (HTML from the editor), always cleaned by {@link HtmlSanitizer}. */
    @Column(columnDefinition = "NVARCHAR(MAX)") // SQL Server: unlimited Unicode text
    private String description;

    /** Order inside the course, starting at 1. Lower comes first. */
    @Column(nullable = false)
    private int position = 1;

    // No-arg constructor required by JPA
    public Module() {
    }

    public Module(Course course, String title, String description, int position) {
        this.course = course;
        this.title = title;
        setDescription(description);
        this.position = position;
    }

    public Course getCourse() {
        return course;
    }

    public void setCourse(Course course) {
        this.course = course;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    /** Sanitizes the HTML before storing it; null/blank becomes null. */
    public void setDescription(String html) {
        this.description = HtmlSanitizer.clean(html);
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    @Override
    public String toString() {
        return "Module{id=" + getId() + ", title=" + title + ", position=" + position + "}";
    }
}
