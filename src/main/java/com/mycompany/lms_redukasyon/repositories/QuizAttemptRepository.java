package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.QuizAttempt;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class QuizAttemptRepository extends GenericRepository<QuizAttempt> {

    public QuizAttemptRepository() {
        super(QuizAttempt.class);
    }

    /** A student's attempts at a quiz, newest first. */
    public List<QuizAttempt> findByStudentAndQuiz(Long studentId, Long quizId) {
        return inEntityManager(em -> em.createQuery(
                "SELECT a FROM QuizAttempt a WHERE a.deleted = false AND a.student.id = :studentId "
              + "AND a.quiz.id = :quizId ORDER BY a.id DESC", QuizAttempt.class)
                .setParameter("studentId", studentId)
                .setParameter("quizId", quizId)
                .getResultList());
    }

    /** Published quizzes per course (course id -> count), ignoring deleted quizzes, modules and courses. */
    public Map<Long, Long> publishedQuizCountByCourse() {
        List<Object[]> rows = inEntityManager(em -> em.createQuery(
                "SELECT q.module.course.id, COUNT(q) FROM Quiz q WHERE q.deleted = false AND q.published = true "
              + "AND q.module.deleted = false AND q.module.course.deleted = false "
              + "GROUP BY q.module.course.id", Object[].class)
                .getResultList());
        return toMap(rows);
    }

    /**
     * How many different published quizzes of each course (course id -> count) a student has passed
     * at least once. A quiz passed three times still counts once.
     */
    public Map<Long, Long> passedQuizCountByCourse(Long studentId) {
        List<Object[]> rows = inEntityManager(em -> em.createQuery(
                "SELECT q.module.course.id, COUNT(DISTINCT q.id) FROM QuizAttempt a JOIN a.quiz q "
              + "WHERE a.deleted = false AND a.passed = true AND a.student.id = :studentId "
              + "AND q.deleted = false AND q.published = true "
              + "AND q.module.deleted = false AND q.module.course.deleted = false "
              + "GROUP BY q.module.course.id", Object[].class)
                .setParameter("studentId", studentId)
                .getResultList());
        return toMap(rows);
    }

    private static Map<Long, Long> toMap(List<Object[]> rows) {
        Map<Long, Long> map = new HashMap<>();
        for (Object[] row : rows) {
            map.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return map;
    }

    public long countByStudentAndQuiz(Long studentId, Long quizId) {
        return inEntityManager(em -> em.createQuery(
                "SELECT COUNT(a) FROM QuizAttempt a WHERE a.deleted = false AND a.student.id = :studentId "
              + "AND a.quiz.id = :quizId", Long.class)
                .setParameter("studentId", studentId)
                .setParameter("quizId", quizId)
                .getSingleResult());
    }
}
