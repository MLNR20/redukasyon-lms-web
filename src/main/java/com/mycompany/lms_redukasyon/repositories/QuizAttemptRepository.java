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

    /** One graded attempt with just what progression needs. Plain values, so it is safe to use after the session closes. */
    public static final class AttemptRow {
        public final long studentId;
        public final long quizId;
        public final String quizTitle;
        public final long courseId;
        public final String courseTitle;
        public final int score;
        public final int maxScore;
        public final boolean passed;
        public final java.time.LocalDateTime date;

        AttemptRow(Object[] r) {
            this.studentId = ((Number) r[0]).longValue();
            this.quizId = ((Number) r[1]).longValue();
            this.quizTitle = String.valueOf(r[2]);
            this.courseId = ((Number) r[3]).longValue();
            this.courseTitle = String.valueOf(r[4]);
            this.score = ((Number) r[5]).intValue();
            this.maxScore = ((Number) r[6]).intValue();
            this.passed = Boolean.TRUE.equals(r[7]);
            this.date = (java.time.LocalDateTime) r[8];
        }

        public int percent() {
            return maxScore == 0 ? 0 : (int) Math.round(100.0 * score / maxScore);
        }
    }

    /**
     * Graded attempts at live, published quizzes (deleted quizzes, modules and courses are ignored), oldest first.
     * Pass a student id for one student, or null for everybody's.
     */
    public List<AttemptRow> attemptRows(Long studentId) {
        List<Object[]> rows = inEntityManager(em -> {
            jakarta.persistence.TypedQuery<Object[]> q = em.createQuery(
                    "SELECT a.student.id, q.id, q.title, q.module.course.id, q.module.course.title, "
                  + "a.score, a.maxScore, a.passed, a.dateCreated "
                  + "FROM QuizAttempt a JOIN a.quiz q "
                  + "WHERE a.deleted = false AND q.deleted = false AND q.published = true "
                  + "AND q.module.deleted = false AND q.module.course.deleted = false "
                  + (studentId == null ? "" : "AND a.student.id = :studentId ")
                  + "ORDER BY a.id", Object[].class);
            if (studentId != null) {
                q.setParameter("studentId", studentId);
            }
            return q.getResultList();
        });
        List<AttemptRow> out = new java.util.ArrayList<>(rows.size());
        for (Object[] row : rows) {
            out.add(new AttemptRow(row));
        }
        return out;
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
