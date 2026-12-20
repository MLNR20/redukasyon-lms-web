package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.Goal;
import com.mycompany.lms_redukasyon.services.GoalService;
import com.mycompany.lms_redukasyon.util.Json;
import java.io.IOException;
import java.util.List;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Goals. Only one is active at a time and names are unique among goals that are not deleted.
 * <pre>
 * GET    /api/goals                        {"goals":[...], "canManage":..}
 * GET    /api/goals?id=3                   one goal
 * POST   /api/goals                        create (no id) or update (id): name, description
 * POST   /api/goals?action=activate&amp;id=3   make it the only active goal
 * POST   /api/goals?action=deactivate&amp;id=3 switch it off
 * DELETE /api/goals?id=3                   soft delete
 * </pre>
 * Everyone signed in may read the active goal; the other goals and every write need GOAL_MANAGE.
 * Writes need the X-Requested-With header (cross-site request guard).
 */
@WebServlet("/api/goals")
public class GoalServlet extends ApiServlet {

    private final GoalService goals = new GoalService();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        read(req, resp, user -> {
            if (req.getParameter("id") != null) {
                Goal goal = goals.get(user, Api.parseId(req.getParameter("id")));
                Api.json(resp, HttpServletResponse.SC_OK, toJson(goal));
                return;
            }
            List<Goal> list = goals.list(user);
            StringBuilder out = new StringBuilder("{\"goals\":[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",").append(toJson(list.get(i)));
            }
            out.append("],\"canManage\":").append(goals.canManage(user)).append('}');
            Api.json(resp, HttpServletResponse.SC_OK, out.toString());
        });
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        write(req, resp, user -> {
            String action = req.getParameter("action");
            String idParam = req.getParameter("id");
            if (action == null) {
                String name = Api.trim(req.getParameter("name"));
                String description = Api.trim(req.getParameter("description"));
                if (Api.isBlank(idParam)) {
                    Api.json(resp, HttpServletResponse.SC_CREATED, toJson(goals.create(user, name, description)));
                } else {
                    Goal saved = goals.update(user, Api.parseId(idParam), name, description);
                    Api.json(resp, HttpServletResponse.SC_OK, toJson(saved));
                }
            } else if ("activate".equals(action) || "deactivate".equals(action)) {
                boolean on = "activate".equals(action);
                goals.setActive(user, Api.parseId(idParam), on);
                Api.json(resp, HttpServletResponse.SC_OK, "{\"active\":" + on + "}");
            } else {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Unknown action.");
            }
        });
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        write(req, resp, user -> {
            goals.delete(user, Api.parseId(req.getParameter("id")));
            Api.json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        });
    }

    private static String toJson(Goal g) {
        return "{\"id\":" + g.getId()
                + ",\"name\":" + Json.quote(g.getName())
                + ",\"description\":" + Json.quote(g.getDescription() == null ? "" : g.getDescription())
                + ",\"active\":" + g.isActive() + "}";
    }
}
