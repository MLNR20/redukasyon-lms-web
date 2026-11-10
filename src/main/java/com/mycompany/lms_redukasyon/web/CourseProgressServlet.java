package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.QuizAttemptRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.Map;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * The signed-in user's progress in every course that has quizzes.
 * <pre>
 * GET /api/course-progress   [{"courseId":1,"totalQuizzes":4,"passedQuizzes":3,"percent":75}, ...]
 * </pre>
 * Progress is the share of a course's <i>published</i> quizzes the user has passed at least once
 * (a quiz passed several times counts once). Courses without published quizzes are left out, and
 * the numbers only concern the caller, so there is nothing about other users to hide. Which
 * courses the caller may see is decided by {@link CourseServlet}; the page only shows progress
 * for courses it listed.
 */
@WebServlet("/api/course-progress")
public class CourseProgressServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(CourseProgressServlet.class.getName());

    private final QuizAttemptRepository attempts = new QuizAttemptRepository();
    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            Map<Long, Long> totals = attempts.publishedQuizCountByCourse();
            Map<Long, Long> passed = attempts.passedQuizCountByCourse(user.getId());

            StringBuilder out = new StringBuilder("[");
            boolean first = true;
            for (Map.Entry<Long, Long> e : totals.entrySet()) {
                long total = e.getValue();
                if (total == 0) {
                    continue;
                }
                Long done = passed.get(e.getKey());
                long passedCount = Math.min(done == null ? 0 : done, total);
                out.append(first ? "" : ",")
                   .append("{\"courseId\":").append(e.getKey())
                   .append(",\"totalQuizzes\":").append(total)
                   .append(",\"passedQuizzes\":").append(passedCount)
                   .append(",\"percent\":").append(Math.round(100.0 * passedCount / total)).append('}');
                first = false;
            }
            Api.json(resp, HttpServletResponse.SC_OK, out.append(']').toString());
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }
}
