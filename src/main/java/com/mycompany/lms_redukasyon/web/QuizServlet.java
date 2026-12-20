package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.Module;
import com.mycompany.lms_redukasyon.models.Quiz;
import com.mycompany.lms_redukasyon.models.QuizQuestion;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.ModuleRepository;
import com.mycompany.lms_redukasyon.repositories.QuizQuestionRepository;
import com.mycompany.lms_redukasyon.repositories.QuizRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * JSON API for quizzes. Many quizzes belong to one module.
 * <pre>
 * GET    /api/quizzes?moduleId=9   the module's quizzes, in order
 * GET    /api/quizzes?id=2         one quiz
 * POST   /api/quizzes              create (moduleId + title) or update (id + title)
 * DELETE /api/quizzes?id=2         soft delete
 * </pre>
 * Questions are managed through {@link QuizQuestionServlet}, taking a quiz through
 * {@link QuizAttemptServlet}. Whoever may see the course sees its <i>published</i> quizzes;
 * the course's owner and admins also see drafts and are the only ones who may create, change
 * or delete quizzes. A draft answers 404 to everyone else. A quiz cannot move to another
 * module, and cannot be published until it has a question. POST/DELETE need the
 * X-Requested-With: XMLHttpRequest header.
 */
@WebServlet("/api/quizzes")
public class QuizServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(QuizServlet.class.getName());
    private static final int MAX_TITLE = 200;
    private static final int MAX_DESCRIPTION = 100_000;
    private static final int MAX_POSITION = 10_000;

    private final QuizRepository quizzes = new QuizRepository();
    private final QuizQuestionRepository questions = new QuizQuestionRepository();
    private final ModuleRepository modules = new ModuleRepository();
    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (req.getParameter("id") != null) {
                Quiz quiz = findQuiz(req.getParameter("id"), user);
                if (quiz == null) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Quiz not found.");
                    return;
                }
                Api.json(resp, HttpServletResponse.SC_OK, toJson(quiz, user));
                return;
            }
            Module module = Api.visibleModule(req.getParameter("moduleId"), user, modules);
            if (module == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Module not found.");
                return;
            }
            boolean publishedOnly = !Auth.canEdit(user, module.getCourse());
            List<Quiz> list = quizzes.findByModule(module.getId(), publishedOnly);
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",").append(toJson(list.get(i), user));
            }
            Api.json(resp, HttpServletResponse.SC_OK, out.append(']').toString());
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

            // Which quiz (update) or which module (create)? Permission comes before validation.
            boolean isNew = Api.isBlank(req.getParameter("id"));
            Quiz quiz;
            Module module;
            if (isNew) {
                module = Api.visibleModule(req.getParameter("moduleId"), user, modules);
                if (module == null) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Module not found.");
                    return;
                }
                quiz = new Quiz();
                quiz.setModule(module);
            } else {
                quiz = findQuiz(req.getParameter("id"), user);
                if (quiz == null) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Quiz not found.");
                    return;
                }
                module = quiz.getModule();
            }
            if (!Auth.canEdit(user, module.getCourse())) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only change quizzes of your own courses.");
                return;
            }

            String title = Api.trim(req.getParameter("title"));
            String description = req.getParameter("description");
            if (title.isEmpty()) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Please enter a title.");
                return;
            }
            if (title.length() > MAX_TITLE) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "The title is too long (max " + MAX_TITLE + " characters).");
                return;
            }
            if (description != null && description.length() > MAX_DESCRIPTION) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "The description is too long.");
                return;
            }

            // Passing score: blank = keep (60 for a new quiz).
            String passing = Api.trim(req.getParameter("passingScore"));
            if (!passing.isEmpty()) {
                Integer score = Api.parseInt(passing, 1, 100);
                if (score == null) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Passing score must be a number from 1 to 100.");
                    return;
                }
                quiz.setPassingScore(score);
            }

            // Attempts: field not sent = keep; sent blank = unlimited.
            String attempts = Api.trim(req.getParameter("maxAttempts"));
            if (req.getParameter("maxAttempts") == null) {
                // keep the current limit
            } else if (attempts.isEmpty()) {
                quiz.setMaxAttempts(null);
            } else {
                Integer max = Api.parseInt(attempts, 1, 100);
                if (max == null) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Attempts must be a number from 1 to 100, or blank for unlimited.");
                    return;
                }
                quiz.setMaxAttempts(max);
            }

            // Position: blank = last on create, unchanged on update.
            String positionParam = Api.trim(req.getParameter("position"));
            if (!positionParam.isEmpty()) {
                Integer position = Api.parseInt(positionParam, 1, MAX_POSITION);
                if (position == null) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Position must be a number from 1 to " + MAX_POSITION + ".");
                    return;
                }
                quiz.setPosition(position);
            } else if (isNew) {
                quiz.setPosition(quizzes.nextPosition(module.getId()));
            }

            // Published: only when the field is sent; a quiz needs at least one question first.
            String published = req.getParameter("published");
            if (published != null) {
                boolean publish = Boolean.parseBoolean(published.trim());
                if (publish && (isNew || questions.findByQuiz(quiz.getId()).isEmpty())) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Add at least one question before publishing.");
                    return;
                }
                quiz.setPublished(publish);
            }

            quiz.setTitle(title);
            quiz.setDescription(description); // sanitized inside the entity
            Quiz saved = quizzes.save(quiz);
            Api.json(resp, isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK, toJson(saved, user));
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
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
            Quiz quiz = findQuiz(req.getParameter("id"), user);
            if (quiz == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Quiz not found.");
                return;
            }
            if (!Auth.canEdit(user, quiz.getModule().getCourse())) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only delete quizzes of your own courses.");
                return;
            }
            quizzes.softDelete(quiz);
            Api.json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    /**
     * The quiz if it is not deleted, its module and course are not deleted and {@code user} may
     * see the course. Drafts are visible only to those who may edit the course.
     */
    private Quiz findQuiz(String idParam, User user) {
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

    private String toJson(Quiz q, User viewer) {
        List<QuizQuestion> qs = questions.findByQuiz(q.getId());
        int points = 0;
        for (QuizQuestion question : qs) {
            points += question.getPoints();
        }
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"id\":").append(q.getId());
        sb.append(",\"moduleId\":").append(q.getModule().getId());
        sb.append(",\"courseId\":").append(q.getModule().getCourse().getId());
        sb.append(",\"title\":").append(Json.quote(q.getTitle()));
        sb.append(",\"description\":").append(Json.quote(q.getDescription() == null ? "" : q.getDescription()));
        sb.append(",\"passingScore\":").append(q.getPassingScore());
        sb.append(",\"maxAttempts\":").append(q.getMaxAttempts() == null ? "null" : q.getMaxAttempts().toString());
        sb.append(",\"published\":").append(q.isPublished());
        sb.append(",\"position\":").append(q.getPosition());
        sb.append(",\"questionCount\":").append(qs.size());
        sb.append(",\"totalPoints\":").append(points);
        sb.append(",\"canEdit\":").append(Auth.canEdit(viewer, q.getModule().getCourse()));
        return sb.append('}').toString();
    }
}
