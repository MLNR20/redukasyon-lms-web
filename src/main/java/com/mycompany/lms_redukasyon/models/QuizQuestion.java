package com.mycompany.lms_redukasyon.models;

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

/** One question of a {@link Quiz}, with its answer {@link QuizOption}s. */
@Entity
@Table(name = "quiz_questions")
public class QuizQuestion extends BaseEntity {

    @ManyToOne(optional = false)
    @JoinColumn(name = "quiz_id", nullable = false)
    private Quiz quiz;

    /** Plain text (rendered with .text(), never as HTML). */
    @Column(name = "question_text", nullable = false, length = 1000)
    private String text;

    @Enumerated(EnumType.STRING)
    @Column(name = "question_type", nullable = false, length = 20)
    private QuestionType type = QuestionType.SINGLE_CHOICE;

    @Column(nullable = false)
    private int points = 1;

    @Column(nullable = false)
    private int position = 1;

    /** Includes soft-deleted options; prefer {@code QuizQuestionRepository.optionsOf(id)} for reads. */
    @OneToMany(mappedBy = "question", fetch = FetchType.LAZY)
    @OrderBy("position ASC, id ASC")
    private List<QuizOption> options = new ArrayList<>();

    public QuizQuestion() {
    }

    public Quiz getQuiz() {
        return quiz;
    }

    public void setQuiz(Quiz quiz) {
        this.quiz = quiz;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public QuestionType getType() {
        return type;
    }

    public void setType(QuestionType type) {
        this.type = type == null ? QuestionType.SINGLE_CHOICE : type;
    }

    public int getPoints() {
        return points;
    }

    public void setPoints(int points) {
        this.points = points;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public List<QuizOption> getOptions() {
        return options;
    }

    @Override
    public String toString() {
        return "QuizQuestion{id=" + getId() + ", type=" + type + ", points=" + points + "}";
    }
}
