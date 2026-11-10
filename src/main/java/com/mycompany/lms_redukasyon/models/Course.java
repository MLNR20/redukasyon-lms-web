package com.mycompany.lms_redukasyon.models;

import com.mycompany.lms_redukasyon.security.HtmlSanitizer;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "courses")
public class Course extends BaseEntity {

    @Column(nullable = false, length = 200)
    private String title;

    /**
     * Rich text (HTML from the editor). Always cleaned by {@link HtmlSanitizer} in
     * {@link #setDescription(String)}, so it is safe to render without escaping.
     */
    @Column(columnDefinition = "NVARCHAR(MAX)") // SQL Server: unlimited Unicode text
    private String description;

    /** Whether students can see the course. */
    @Column(name = "is_published", nullable = false)
    private boolean published = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CourseStatus status = CourseStatus.DRAFT;

    /** The teacher (user) who owns the course. Only the owner and admins may change it. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "teacher_id", nullable = false)
    private User teacher;

    /**
     * One course has many modules (the foreign key lives on {@link Module#getCourse()}).
     * Includes soft-deleted modules, so prefer {@code ModuleRepository.findByCourse(id)}
     * for reads; use {@link #addModule(Module)} to attach a new one.
     */
    @OneToMany(mappedBy = "course", fetch = FetchType.LAZY)
    @OrderBy("position ASC, id ASC")
    private List<Module> modules = new ArrayList<>();

    // No-arg constructor required by JPA
    public Course() {
    }

    public List<Module> getModules() {
        return modules;
    }

    /** Keeps both sides of the relationship in step. Save the module (not the course) afterwards. */
    public void addModule(Module module) {
        modules.add(module);
        module.setCourse(this);
    }

    public Course(String title, String description, boolean published, CourseStatus status, User teacher) {
        this.title = title;
        setDescription(description);
        this.published = published;
        this.status = status == null ? CourseStatus.DRAFT : status;
        this.teacher = teacher;
    }

    public User getTeacher() {
        return teacher;
    }

    public void setTeacher(User teacher) {
        this.teacher = teacher;
    }

    /** True if {@code user} is this course's owner. */
    public boolean isOwnedBy(User user) {
        return user != null && teacher != null && teacher.getId() != null && teacher.getId().equals(user.getId());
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

    public boolean isPublished() {
        return published;
    }

    public void setPublished(boolean published) {
        this.published = published;
    }

    public CourseStatus getStatus() {
        return status;
    }

    public void setStatus(CourseStatus status) {
        this.status = status == null ? CourseStatus.DRAFT : status;
    }

    @Override
    public String toString() {
        return "Course{id=" + getId() + ", title=" + title + ", status=" + status + ", published=" + published + "}";
    }
}
