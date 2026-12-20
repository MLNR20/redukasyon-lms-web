package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.services.AwardService;
import com.mycompany.lms_redukasyon.services.ProgressionService;
import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserAward;
import com.mycompany.lms_redukasyon.models.UserType;
import com.mycompany.lms_redukasyon.repositories.QuizAttemptRepository;
import com.mycompany.lms_redukasyon.repositories.QuizAttemptRepository.AttemptRow;
import com.mycompany.lms_redukasyon.repositories.UserAwardRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * XP, level and course progress.
 * <pre>
 * GET /api/progression               the signed-in user's own progression
 * GET /api/progression?userId=7      someone else's (needs PROGRESS_VIEW_ALL)
 * GET /api/progression?scope=all     every student, best first (needs PROGRESS_VIEW_ALL)
 * </pre>
 * Everything is worked out from existing quiz attempts, see {@link ProgressionService}. Looking at your
 * own progression also catches up any automatic awards you already qualify for.
 */
@WebServlet("/api/progression")
public class ProgressionServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(ProgressionServlet.class.getName());

    private final QuizAttemptRepository attempts = new QuizAttemptRepository();
    private final UserAwardRepository userAwards = new UserAwardRepository();
    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User viewer = Auth.currentUser(req, users);
            if (viewer == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            boolean seeAll = Auth.can(viewer, PermissionType.PROGRESS_VIEW_ALL);

            if ("all".equals(req.getParameter("scope"))) {
                if (!seeAll) {
                    Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                    return;
                }
                Api.json(resp, HttpServletResponse.SC_OK, overview());
                return;
            }

            User target = viewer;
            String userParam = req.getParameter("userId");
            if (!Api.isBlank(userParam) && !String.valueOf(viewer.getId()).equals(userParam.trim())) {
                if (!seeAll) {
                    Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                    return;
                }
                Long id = Api.parseId(userParam);
                Optional<User> found = id == null ? Optional.<User>empty() : users.findById(id);
                if (!found.isPresent()) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "User not found.");
                    return;
                }
                target = found.get();
            } else {
                AwardService.evaluateQuietly(viewer); // catch up on awards earned before they existed
            }
            Api.json(resp, HttpServletResponse.SC_OK, one(target, viewer));
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ one person

    private String one(User target, User viewer) {
        ProgressionService.Stats s = ProgressionService.computeFor(target.getId(), attempts);

        StringBuilder sb = new StringBuilder("{");
        sb.append("\"userId\":").append(target.getId());
        sb.append(",\"name\":").append(Json.quote(target.getFirstName() + " " + target.getLastName()));
        sb.append(",\"self\":").append(target.getId().equals(viewer.getId()));
        sb.append(",\"xp\":").append(s.xp);
        sb.append(",\"level\":").append(s.level);
        sb.append(",\"levelStartXp\":").append(s.levelStartXp);
        sb.append(",\"nextLevelXp\":").append(s.nextLevelXp);
        sb.append(",\"passedQuizzes\":").append(s.passedQuizzes);
        sb.append(",\"attempts\":").append(s.attempts);
        sb.append(",\"perfectScores\":").append(s.perfectScores);
        sb.append(",\"coursesCompleted\":").append(s.coursesCompleted);
        sb.append(",\"averagePercent\":").append(s.averagePercent);

        sb.append(",\"courses\":[");
        for (int i = 0; i < s.courses.size(); i++) {
            ProgressionService.CourseProgress c = s.courses.get(i);
            sb.append(i == 0 ? "" : ",").append("{\"courseId\":").append(c.courseId)
              .append(",\"title\":").append(Json.quote(c.title))
              .append(",\"totalQuizzes\":").append(c.totalQuizzes)
              .append(",\"passedQuizzes\":").append(c.passedQuizzes)
              .append(",\"percent\":").append(c.percent)
              .append(",\"averageBest\":").append(c.averageBest).append('}');
        }
        sb.append("],\"recent\":[");
        for (int i = 0; i < s.recent.size(); i++) {
            AttemptRow r = s.recent.get(i);
            sb.append(i == 0 ? "" : ",").append("{\"quizId\":").append(r.quizId)
              .append(",\"quiz\":").append(Json.quote(r.quizTitle))
              .append(",\"course\":").append(Json.quote(r.courseTitle))
              .append(",\"percent\":").append(r.percent())
              .append(",\"passed\":").append(r.passed)
              .append(",\"date\":").append(Json.quote(String.valueOf(r.date))).append('}');
        }
        sb.append("],\"awards\":[");
        List<UserAward> earned = userAwards.findByUser(target.getId());
        for (int i = 0; i < earned.size(); i++) {
            UserAward ua = earned.get(i);
            sb.append(i == 0 ? "" : ",").append("{\"name\":").append(Json.quote(ua.getAward().getName()))
              .append(",\"icon\":").append(Json.quote(ua.getAward().getIcon()))
              .append(",\"description\":").append(Json.quote(ua.getAward().getDescription() == null ? "" : ua.getAward().getDescription()))
              .append(",\"date\":").append(Json.quote(String.valueOf(ua.getDateCreated()))).append('}');
        }
        return sb.append("]}").toString();
    }

    // ------------------------------------------------------------------ everybody

    private String overview() {
        Map<Long, ProgressionService.Stats> stats = ProgressionService.computeAll(attempts);
        Map<Long, Long> awardCounts = userAwards.countByUser();

        List<Object[]> rows = new ArrayList<>(); // {User, Stats}
        for (User u : users.findAllActiveOrdered()) {
            ProgressionService.Stats s = stats.get(u.getId());
            // Students are always listed (even before their first quiz); anyone else only once they took one.
            if (s != null || UserType.STUDENT.name().equals(u.getRole().getName())) {
                rows.add(new Object[] {u, s != null ? s : new ProgressionService.Stats(u.getId())});
            }
        }
        Collections.sort(rows, new Comparator<Object[]>() {
            @Override
            public int compare(Object[] a, Object[] b) {
                return Integer.compare(((ProgressionService.Stats) b[1]).xp, ((ProgressionService.Stats) a[1]).xp);
            }
        });

        StringBuilder sb = new StringBuilder("{\"students\":[");
        for (int i = 0; i < rows.size(); i++) {
            User u = (User) rows.get(i)[0];
            ProgressionService.Stats s = (ProgressionService.Stats) rows.get(i)[1];
            Long awards = awardCounts.get(u.getId());
            sb.append(i == 0 ? "" : ",").append("{\"userId\":").append(u.getId())
              .append(",\"name\":").append(Json.quote(u.getFirstName() + " " + u.getLastName()))
              .append(",\"username\":").append(Json.quote(u.getUsername()))
              .append(",\"xp\":").append(s.xp)
              .append(",\"level\":").append(s.level)
              .append(",\"passedQuizzes\":").append(s.passedQuizzes)
              .append(",\"coursesCompleted\":").append(s.coursesCompleted)
              .append(",\"averagePercent\":").append(s.averagePercent)
              .append(",\"awards\":").append(awards == null ? 0 : awards).append('}');
        }
        return sb.append("]}").toString();
    }
}
