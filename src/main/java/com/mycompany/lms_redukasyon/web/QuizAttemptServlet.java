package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.services.AwardService;
import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.Award;
import com.mycompany.lms_redukasyon.models.Module;
import com.mycompany.lms_redukasyon.models.Quiz;
import com.mycompany.lms_redukasyon.models.QuizAttempt;
import com.mycompany.lms_redukasyon.models.QuizOption;
import com.mycompany.lms_redukasyon.models.QuizQuestion;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.QuizAttemptRepository;
import com.mycompany.lms_redukasyon.repositories.QuizQuestionRepository;
import com.mycompany.lms_redukasyon.repositories.QuizRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Taking a quiz.
 * <pre>
 * GET  /api/quiz-attempts?quizId=2   the quiz as a student sees it (questions and options, NO answers)
 *                                    plus the signed-in user's earlier attempts
 * POST /api/quiz-attempts            submit: quizId plus answer_&lt;questionId&gt; = optionId (repeat for several)
 * </pre>
 * A student must be able to see the course and the quiz must be published; the quiz's
 * {@code maxAttempts} is enforced here. A question scores its points only when the chosen options
 * are exactly the correct ones. The result says which questions were right but never reveals the
 * correct options. Teachers and admins who may edit the course can try the quiz as a preview: it
 * is graded the same way but nothing is saved and attempts are not limited.
 * POST needs the X-Requested-With: XMLHttpRequest header.
 */
@WebServlet("/api/quiz-attempts")
public class QuizAttemptServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(QuizAttemptServlet.class.getName());

    private final QuizAttemptRepository attempts = new QuizAttemptRepository();
    private final QuizQuestionRepository questions = new QuizQuestionRepository();
    private final QuizRepository quizzes = new QuizRepository();
    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            Quiz quiz = findTakeableQuiz(req.getParameter("quizId"), user);
            if (quiz == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Quiz not found.");
                return;
            }
            boolean preview = Auth.canEdit(user, quiz.getModule().getCourse());
            List<QuizAttempt> mine = preview ? Collections.<QuizAttempt>emptyList()
                    : attempts.findByStudentAndQuiz(user.getId(), quiz.getId());

            List<QuizQuestion> list = questions.findByQuiz(quiz.getId());
            Map<Long, List<QuizOption>> options = questions.optionsByQuestion(quiz.getId());
            int total = 0;
            StringBuilder qs = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                QuizQuestion q = list.get(i);
                total += q.getPoints();
                qs.append(i == 0 ? "" : ",").append("{\"id\":").append(q.getId())
                  .append(",\"text\":").append(Json.quote(q.getText()))
                  .append(",\"type\":").append(Json.quote(q.getType().name()))
                  .append(",\"points\":").append(q.getPoints())
                  .append(",\"options\":[");
                List<QuizOption> opts = options.get(q.getId());
                for (int j = 0; opts != null && j < opts.size(); j++) {
                    qs.append(j == 0 ? "" : ",").append("{\"id\":").append(opts.get(j).getId())
                      .append(",\"text\":").append(Json.quote(opts.get(j).getText())).append('}');
                }
                qs.append("]}");
            }
            qs.append(']');

            StringBuilder past = new StringBuilder("[");
            for (int i = 0; i < mine.size(); i++) {
                past.append(i == 0 ? "" : ",").append(attemptJson(mine.get(i)));
            }
            past.append(']');

            Integer max = quiz.getMaxAttempts();
            StringBuilder sb = new StringBuilder("{");
            sb.append("\"id\":").append(quiz.getId());
            sb.append(",\"courseId\":").append(quiz.getModule().getCourse().getId());
            sb.append(",\"title\":").append(Json.quote(quiz.getTitle()));
            sb.append(",\"description\":").append(Json.quote(quiz.getDescription() == null ? "" : quiz.getDescription()));
            sb.append(",\"passingScore\":").append(quiz.getPassingScore());
            sb.append(",\"maxAttempts\":").append(max == null ? "null" : max.toString());
            sb.append(",\"attemptsLeft\":").append(preview || max == null ? "null" : String.valueOf(Math.max(0, max - mine.size())));
            sb.append(",\"preview\":").append(preview);
            sb.append(",\"totalPoints\":").append(total);
            sb.append(",\"questions\":").append(qs);
            sb.append(",\"attempts\":").append(past);
            Api.json(resp, HttpServletResponse.SC_OK, sb.append('}').toString());
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.isAjax(req)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            Quiz quiz = findTakeableQuiz(req.getParameter("quizId"), user);
            if (quiz == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Quiz not found.");
                return;
            }
            boolean preview = Auth.canEdit(user, quiz.getModule().getCourse());
            if (!preview && quiz.getMaxAttempts() != null
                    && attempts.countByStudentAndQuiz(user.getId(), quiz.getId()) >= quiz.getMaxAttempts()) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "You have used all your attempts.");
                return;
            }

            List<QuizQuestion> list = questions.findByQuiz(quiz.getId());
            if (list.isEmpty()) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "This quiz has no questions yet.");
                return;
            }
            Map<Long, List<QuizOption>> options = questions.optionsByQuestion(quiz.getId());

            int score = 0;
            int max = 0;
            StringBuilder review = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                QuizQuestion q = list.get(i);
                max += q.getPoints();

                Set<Long> correct = new HashSet<>();
                for (QuizOption o : nullToEmpty(options.get(q.getId()))) {
                    if (o.isCorrect()) {
                        correct.add(o.getId());
                    }
                }
                // Only ids that really belong to this question count; anything else is ignored.
                Set<Long> chosen = new HashSet<>();
                String[] given = req.getParameterValues("answer_" + q.getId());
                for (int j = 0; given != null && j < given.length; j++) {
                    Long optionId = Api.parseId(given[j]);
                    if (optionId != null && containsId(options.get(q.getId()), optionId)) {
                        chosen.add(optionId);
                    }
                }
                boolean right = !correct.isEmpty() && chosen.equals(correct);
                if (right) {
                    score += q.getPoints();
                }
                review.append(i == 0 ? "" : ",").append("{\"questionId\":").append(q.getId())
                      .append(",\"correct\":").append(right).append('}');
            }
            review.append(']');

            int percent = max == 0 ? 0 : (int) Math.round(100.0 * score / max);
            boolean passed = percent >= quiz.getPassingScore();
            StringBuilder newAwards = new StringBuilder("[");
            if (!preview) {
                attempts.save(new QuizAttempt(quiz, user, score, max, passed));
                // Hand out any automatic awards this attempt just unlocked (never fails the result).
                boolean firstAward = true;
                for (Award a : AwardService.evaluateQuietly(user)) {
                    newAwards.append(firstAward ? "" : ",").append("{\"name\":").append(Json.quote(a.getName()))
                             .append(",\"icon\":").append(Json.quote(a.getIcon())).append('}');
                    firstAward = false;
                }
            }
            newAwards.append(']');

            StringBuilder sb = new StringBuilder("{");
            sb.append("\"score\":").append(score);
            sb.append(",\"maxScore\":").append(max);
            sb.append(",\"percent\":").append(percent);
            sb.append(",\"passed\":").append(passed);
            sb.append(",\"passingScore\":").append(quiz.getPassingScore());
            sb.append(",\"preview\":").append(preview);
            sb.append(",\"review\":").append(review);
            sb.append(",\"newAwards\":").append(newAwards);
            Api.json(resp, HttpServletResponse.SC_CREATED, sb.append('}').toString());
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    /**
     * The quiz if it is live, {@code user} may see its course, and it is published (course editors
     * may open drafts to preview them); otherwise null.
     */
    private Quiz findTakeableQuiz(String idParam, User user) {
        Long id = Api.parseId(idParam);
        Optional<Quiz> found = id == null ? Optional.<Quiz>empty() : quizzes.findById(id);
        if (!found.isPresent()) {
            return null;
        }
        Quiz quiz = found.get();
        Module module = quiz.getModule();
        if (module.isDeleted() || module.getCourse().isDeleted() || !Auth.canView(user, module.getCourse())) {
            return null;
        }
        return quiz.isPublished() || Auth.canEdit(user, module.getCourse()) ? quiz : null;
    }

    private static boolean containsId(List<QuizOption> options, Long id) {
        for (QuizOption o : nullToEmpty(options)) {
            if (o.getId().equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static List<QuizOption> nullToEmpty(List<QuizOption> list) {
        return list == null ? new ArrayList<QuizOption>() : list;
    }

    private static String attemptJson(QuizAttempt a) {
        return "{\"id\":" + a.getId()
                + ",\"score\":" + a.getScore()
                + ",\"maxScore\":" + a.getMaxScore()
                + ",\"percent\":" + a.getPercent()
                + ",\"passed\":" + a.isPassed()
                + ",\"date\":" + Json.quote(a.getDateCreated() == null ? "" : a.getDateCreated().toString()) + "}";
    }
}
