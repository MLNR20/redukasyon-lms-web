package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A graded submission of a {@link Quiz} by one student. Written once, never edited. */
@Entity
@Table(name = "quiz_attempts")
public class QuizAttempt extends BaseEntity {

    @ManyToOne(optional = false)
    @JoinColumn(name = "quiz_id", nullable = false)
    private Quiz quiz;

    @ManyToOne(optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    /** Points earned. */
    @Column(nullable = false)
    private int score;

    /** Points available when the quiz was taken. */
    @Column(name = "max_score", nullable = false)
    private int maxScore;

    @Column(nullable = false)
    private boolean passed;

    public QuizAttempt() {
    }

    public QuizAttempt(Quiz quiz, User student, int score, int maxScore, boolean passed) {
        this.quiz = quiz;
        this.student = student;
        this.score = score;
        this.maxScore = maxScore;
        this.passed = passed;
    }

    public Quiz getQuiz() {
        return quiz;
    }

    public User getStudent() {
        return student;
    }

    public int getScore() {
        return score;
    }

    public int getMaxScore() {
        return maxScore;
    }

    public boolean isPassed() {
        return passed;
    }

    /** Score as a whole percentage (0 when the quiz had no points). */
    public int getPercent() {
        return maxScore == 0 ? 0 : (int) Math.round(100.0 * score / maxScore);
    }
}
