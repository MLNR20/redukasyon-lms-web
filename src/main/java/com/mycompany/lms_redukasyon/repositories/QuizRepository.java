package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Quiz;
import java.util.List;

public class QuizRepository extends GenericRepository<Quiz> {

    public QuizRepository() {
        super(Quiz.class);
    }

    /**
     * The active quizzes of a module, in module order (many quizzes per module).
     *
     * @param publishedOnly true for what students see, false for everything (course managers)
     */
    public List<Quiz> findByModule(Long moduleId, boolean publishedOnly) {
        return inEntityManager(em -> em.createQuery(
                "SELECT q FROM Quiz q WHERE q.deleted = false AND q.module.id = :moduleId"
              + (publishedOnly ? " AND q.published = true" : "")
              + " ORDER BY q.position, q.id", Quiz.class)
                .setParameter("moduleId", moduleId)
                .getResultList());
    }

    /** The position a new quiz should take: one after the last active quiz of the module. */
    public int nextPosition(Long moduleId) {
        Integer max = inEntityManager(em -> em.createQuery(
                "SELECT MAX(q.position) FROM Quiz q WHERE q.deleted = false AND q.module.id = :moduleId",
                Integer.class)
                .setParameter("moduleId", moduleId)
                .getSingleResult());
        return max == null ? 1 : max + 1;
    }
}
