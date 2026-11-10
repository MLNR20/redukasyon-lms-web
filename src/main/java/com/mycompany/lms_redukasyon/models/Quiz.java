package com.mycompany.lms_redukasyon.models;

import com.mycompany.lms_redukasyon.security.HtmlSanitizer;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

/**
 * A graded set of questions. <b>Many quizzes belong to one {@link Module}</b>; this side owns the
 * foreign key ({@code module_id}).
 */
@Entity
@Table(name = "quizzes")
public class Quiz extends BaseEntity {

    @ManyToOne(optional = false)
    @JoinColumn(name = "module_id", nullable = false)
    private Module module;

    @Column(nullable = false, length = 200)
    private String title;

    /** Instructions shown before the quiz. Rich text, always cleaned by {@link HtmlSanitizer}. */
    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String description;

    /** Percentage (0-100) a student must reach to pass. */
    @Column(name = "passing_score", nullable = false)
    private int passingScore = 60;

    /** How many times one student may take it; null means unlimited. */
    @Column(name = "max_attempts")
    private Integer maxAttempts;

    /** Whether students can see and take it. */
    @Column(name = "is_published", nullable = false)
    private boolean published = false;

    /** Order inside the module, starting at 1. */
    @Column(nullable = false)
    private int position = 1;

    /** Includes soft-deleted questions; prefer {@code QuizQuestionRepository.findByQuiz(id)} for reads. */
    @OneToMany(mappedBy = "quiz", fetch = FetchType.LAZY)
    @OrderBy("position ASC, id ASC")
    private List<QuizQuestion> questions = new ArrayList<>();

    public Quiz() {
    }

    public Module getModule() {
        return module;
    }

    public void setModule(Module module) {
        this.module = module;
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

    public int getPassingScore() {
        return passingScore;
    }

    public void setPassingScore(int passingScore) {
        this.passingScore = passingScore;
    }

    public Integer getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(Integer maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public boolean isPublished() {
        return published;
    }

    public void setPublished(boolean published) {
        this.published = published;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public List<QuizQuestion> getQuestions() {
        return questions;
    }

    @Override
    public String toString() {
        return "Quiz{id=" + getId() + ", title=" + title + ", published=" + published + "}";
    }
}
