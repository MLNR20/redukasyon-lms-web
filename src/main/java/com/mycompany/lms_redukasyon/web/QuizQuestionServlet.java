package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.Module;
import com.mycompany.lms_redukasyon.models.QuestionType;
import com.mycompany.lms_redukasyon.models.Quiz;
import com.mycompany.lms_redukasyon.models.QuizOption;
import com.mycompany.lms_redukasyon.models.QuizQuestion;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.LiveRowRules;
import com.mycompany.lms_redukasyon.repositories.QuizQuestionRepository;
import com.mycompany.lms_redukasyon.repositories.QuizRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.ArrayList;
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
 * JSON API for authoring the questions of a quiz. Everything here (including reading) is for
 * the course's owner and admins only, because the answers include which options are correct.
 * Students get the questions through {@link QuizAttemptServlet}, without the answers.
 * <pre>
 * GET    /api/quiz-questions?quizId=2   the quiz's questions with options, in order
 * GET    /api/quiz-questions?id=5       one question
 * POST   /api/quiz-questions            create (quizId + text) or update (id + text)
 * DELETE /api/quiz-questions?id=5       soft delete
 * </pre>
 * POST fields: {@code text}, {@code type} (SINGLE_CHOICE, MULTIPLE_CHOICE, TRUE_FALSE),
 * {@code points}, {@code position}, then the options as repeated {@code option} fields and the
 * correct ones as repeated {@code correct} fields holding the 0-based index of the option.
 * TRUE_FALSE ignores {@code option}: it always gets True and False, and one {@code correct} (0 or 1).
 * Saving a question replaces all its options. POST/DELETE need the X-Requested-With header.
 * The text is unique among the quiz's live questions (409 otherwise); deleting a question frees it.
 */
@WebServlet("/api/quiz-questions")
public class QuizQuestionServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(QuizQuestionServlet.class.getName());
    private static final int MAX_TEXT = 1000;
    private static final int MAX_OPTION = 500;
    private static final int MAX_OPTIONS = 10;
    private static final int MAX_POINTS = 100;
    private static final int MAX_POSITION = 10_000;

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
            if (req.getParameter("id") != null) {
                QuizQuestion question = findQuestion(req.getParameter("id"), user);
                if (question == null) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Question not found.");
                    return;
                }
                Map<Long, List<QuizOption>> options = questions.optionsByQuestion(question.getQuiz().getId());
                Api.json(resp, HttpServletResponse.SC_OK, toJson(question, options.get(question.getId())));
                return;
            }
            Quiz quiz = findQuiz(req.getParameter("quizId"), user);
            if (quiz == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Quiz not found.");
                return;
            }
            Map<Long, List<QuizOption>> options = questions.optionsByQuestion(quiz.getId());
            List<QuizQuestion> list = questions.findByQuiz(quiz.getId());
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",").append(toJson(list.get(i), options.get(list.get(i).getId())));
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

            boolean isNew = Api.isBlank(req.getParameter("id"));
            QuizQuestion question;
            Quiz quiz;
            if (isNew) {
                quiz = findQuiz(req.getParameter("quizId"), user);
                if (quiz == null) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Quiz not found.");
                    return;
                }
                question = new QuizQuestion();
                question.setQuiz(quiz);
            } else {
                question = findQuestion(req.getParameter("id"), user);
                if (question == null) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Question not found.");
                    return;
                }
                quiz = question.getQuiz();
            }

            String text = Api.trim(req.getParameter("text"));
            if (text.isEmpty()) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Please enter the question.");
                return;
            }
            if (text.length() > MAX_TEXT) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "The question is too long (max " + MAX_TEXT + " characters).");
                return;
            }
            QuestionType type = parseType(req.getParameter("type"));
            if (type == null) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Choose SINGLE_CHOICE, MULTIPLE_CHOICE or TRUE_FALSE.");
                return;
            }
            String pointsParam = Api.trim(req.getParameter("points"));
            // Blank = 1 point on create, unchanged on update.
            Integer points = pointsParam.isEmpty() ? Integer.valueOf(isNew ? 1 : question.getPoints())
                                                   : Api.parseInt(pointsParam, 1, MAX_POINTS);
            if (points == null) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Points must be a number from 1 to " + MAX_POINTS + ".");
                return;
            }

            List<QuizOption> options = new ArrayList<>();
            String problem = buildOptions(type, req.getParameterValues("option"), req.getParameterValues("correct"), options);
            if (problem != null) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, problem);
                return;
            }

            // Position: blank = last on create, unchanged on update.
            String positionParam = Api.trim(req.getParameter("position"));
            if (!positionParam.isEmpty()) {
                Integer position = Api.parseInt(positionParam, 1, MAX_POSITION);
                if (position == null) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Position must be a number from 1 to " + MAX_POSITION + ".");
                    return;
                }
                question.setPosition(position);
            } else if (isNew) {
                question.setPosition(questions.nextPosition(quiz.getId()));
            }

            question.setText(text);
            question.setType(type);
            question.setPoints(points);
            QuizQuestion saved;
            try {
                saved = questions.saveWithOptions(question, options);
            } catch (LiveRowRules.NameTakenException e) {
                Api.error(resp, HttpServletResponse.SC_CONFLICT, "This quiz already has that question.");
                return;
            }
            Api.json(resp, isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK, toJson(saved, options));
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
            QuizQuestion question = findQuestion(req.getParameter("id"), user);
            if (question == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Question not found.");
                return;
            }
            Quiz quiz = question.getQuiz();
            // A published quiz must keep at least one question.
            if (quiz.isPublished() && questions.findByQuiz(quiz.getId()).size() <= 1) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Unpublish the quiz before deleting its last question.");
                return;
            }
            questions.softDelete(question);
            Api.json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Fills {@code out} from the submitted fields.
     *
     * @return null when valid, otherwise the message to show
     */
    private static String buildOptions(QuestionType type, String[] texts, String[] correctParams, List<QuizOption> out) {
        Set<Integer> correct = new HashSet<>();
        if (correctParams != null) {
            for (String c : correctParams) {
                Integer index = Api.parseInt(c, 0, MAX_OPTIONS - 1);
                if (index == null) {
                    return "A correct answer is not valid.";
                }
                correct.add(index);
            }
        }

        if (type == QuestionType.TRUE_FALSE) {
            if (correct.size() != 1 || !(correct.contains(0) || correct.contains(1))) {
                return "Choose whether the answer is True or False.";
            }
            out.add(new QuizOption(null, "True", correct.contains(0), 1));
            out.add(new QuizOption(null, "False", correct.contains(1), 2));
            return null;
        }

        if (texts == null || texts.length < 2) {
            return "Add at least two options.";
        }
        if (texts.length > MAX_OPTIONS) {
            return "A question can have at most " + MAX_OPTIONS + " options.";
        }
        for (int i = 0; i < texts.length; i++) {
            String t = Api.trim(texts[i]);
            if (t.isEmpty()) {
                return "Fill in every option or remove the empty ones.";
            }
            if (t.length() > MAX_OPTION) {
                return "An option is too long (max " + MAX_OPTION + " characters).";
            }
            out.add(new QuizOption(null, t, correct.contains(i), i + 1));
        }
        for (int index : correct) {
            if (index >= texts.length) {
                return "A correct answer is not valid.";
            }
        }
        if (correct.isEmpty()) {
            return "Mark at least one option as correct.";
        }
        if (type == QuestionType.SINGLE_CHOICE && correct.size() != 1) {
            return "A single-choice question has exactly one correct option.";
        }
        return null;
    }

    /** The quiz if it is live and {@code user} may edit its course; otherwise null (404, like a missing one). */
    private Quiz findQuiz(String idParam, User user) {
        Long id = Api.parseId(idParam);
        Optional<Quiz> found = id == null ? Optional.<Quiz>empty() : quizzes.findById(id);
        if (!found.isPresent()) {
            return null;
        }
        Module module = found.get().getModule();
        return !module.isDeleted() && !module.getCourse().isDeleted() && Auth.canEdit(user, module.getCourse())
                ? found.get() : null;
    }

    private QuizQuestion findQuestion(String idParam, User user) {
        Long id = Api.parseId(idParam);
        Optional<QuizQuestion> found = id == null ? Optional.<QuizQuestion>empty() : questions.findById(id);
        if (!found.isPresent()) {
            return null;
        }
        Quiz quiz = found.get().getQuiz();
        Module module = quiz.getModule();
        return !quiz.isDeleted() && !module.isDeleted() && !module.getCourse().isDeleted()
                && Auth.canEdit(user, module.getCourse()) ? found.get() : null;
    }

    private static QuestionType parseType(String s) {
        try {
            return s == null ? null : QuestionType.valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String toJson(QuizQuestion q, List<QuizOption> options) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"id\":").append(q.getId());
        sb.append(",\"quizId\":").append(q.getQuiz().getId());
        sb.append(",\"text\":").append(Json.quote(q.getText()));
        sb.append(",\"type\":").append(Json.quote(q.getType().name()));
        sb.append(",\"points\":").append(q.getPoints());
        sb.append(",\"position\":").append(q.getPosition());
        sb.append(",\"options\":[");
        if (options != null) {
            for (int i = 0; i < options.size(); i++) {
                QuizOption o = options.get(i);
                sb.append(i == 0 ? "" : ",").append("{\"id\":").append(o.getId())
                  .append(",\"text\":").append(Json.quote(o.getText()))
                  .append(",\"correct\":").append(o.isCorrect()).append('}');
            }
        }
        return sb.append("]}").toString();
    }
}
