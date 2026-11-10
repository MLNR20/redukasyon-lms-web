package com.mycompany.lms_redukasyon.models;

/** How a {@link QuizQuestion} is answered. */
public enum QuestionType {
    /** Pick exactly one option. */
    SINGLE_CHOICE,
    /** Pick every correct option; all-or-nothing. */
    MULTIPLE_CHOICE,
    /** Two fixed options, "True" and "False". */
    TRUE_FALSE
}
