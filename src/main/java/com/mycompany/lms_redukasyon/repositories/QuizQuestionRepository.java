package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.QuizOption;
import com.mycompany.lms_redukasyon.models.QuizQuestion;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class QuizQuestionRepository extends GenericRepository<QuizQuestion> {

    public QuizQuestionRepository() {
        super(QuizQuestion.class);
    }

    /** The active questions of a quiz, in quiz order. */
    public List<QuizQuestion> findByQuiz(Long quizId) {
        return inEntityManager(em -> em.createQuery(
                "SELECT q FROM QuizQuestion q WHERE q.deleted = false AND q.quiz.id = :quizId "
              + "ORDER BY q.position, q.id", QuizQuestion.class)
                .setParameter("quizId", quizId)
                .getResultList());
    }

    /** The position a new question should take: one after the last active question of the quiz. */
    public int nextPosition(Long quizId) {
        Integer max = inEntityManager(em -> em.createQuery(
                "SELECT MAX(q.position) FROM QuizQuestion q WHERE q.deleted = false AND q.quiz.id = :quizId",
                Integer.class)
                .setParameter("quizId", quizId)
                .getSingleResult());
        return max == null ? 1 : max + 1;
    }

    /** Active options of every active question of a quiz, grouped by question id, each list in option order. */
    public Map<Long, List<QuizOption>> optionsByQuestion(Long quizId) {
        List<QuizOption> all = inEntityManager(em -> em.createQuery(
                "SELECT o FROM QuizOption o WHERE o.deleted = false AND o.question.deleted = false "
              + "AND o.question.quiz.id = :quizId ORDER BY o.position, o.id", QuizOption.class)
                .setParameter("quizId", quizId)
                .getResultList());
        Map<Long, List<QuizOption>> grouped = new LinkedHashMap<>();
        for (QuizOption o : all) {
            Long questionId = o.getQuestion().getId();
            List<QuizOption> list = grouped.get(questionId);
            if (list == null) {
                list = new ArrayList<>();
                grouped.put(questionId, list);
            }
            list.add(o);
        }
        return grouped;
    }

    /**
     * Saves a question and replaces its options in ONE transaction, so a question never ends up with
     * half its options. Old options are soft-deleted; {@code options} are inserted fresh (their
     * {@code question} is set here).
     *
     * @throws LiveRowRules.NameTakenException if the quiz already has a live question with this text
     */
    public QuizQuestion saveWithOptions(QuizQuestion question, List<QuizOption> options) {
        return inTransaction(em -> {
            LiveRowRules.requireUniqueName(em, QuizQuestion.class, "text", question.getText(), question.getId(),
                    "quiz.id", question.getQuiz().getId());
            QuizQuestion saved;
            if (question.getId() == null) {
                em.persist(question);
                saved = question;
            } else {
                saved = em.merge(question);
                List<QuizOption> old = em.createQuery(
                        "SELECT o FROM QuizOption o WHERE o.deleted = false AND o.question.id = :id", QuizOption.class)
                        .setParameter("id", saved.getId())
                        .getResultList();
                for (QuizOption o : old) {
                    o.markDeleted();
                }
            }
            for (QuizOption o : options) {
                o.setQuestion(saved);
                em.persist(o);
            }
            return saved;
        });
    }
}
