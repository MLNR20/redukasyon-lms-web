package com.mycompany.lms_redukasyon.models;

/** How an {@link Award} is earned. Everything except MANUAL is granted automatically from a student's progress. */
public enum AwardCriteria {
    /** Granted by hand by someone holding AWARD_GRANT. */
    MANUAL("Granted by a teacher"),
    /** Number of different quizzes passed. */
    QUIZZES_PASSED("Quizzes passed"),
    /** Number of attempts that scored every point. */
    PERFECT_SCORES("Perfect scores"),
    /** Number of courses whose published quizzes are all passed. */
    COURSES_COMPLETED("Courses completed"),
    /** The level reached (see ProgressionService). */
    LEVEL_REACHED("Level reached");

    private final String label;

    AwardCriteria(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isAutomatic() {
        return this != MANUAL;
    }
}
