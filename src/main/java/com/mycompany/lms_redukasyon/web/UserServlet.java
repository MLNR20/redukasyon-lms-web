package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.services.NotificationService;
import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.NotificationType;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.Role;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserType;
import com.mycompany.lms_redukasyon.repositories.RoleRepository;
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
 * The people in the LMS and the role each one has (role assignment).
 * <pre>
 * GET  /api/users                  {"users":[...], "roles":[...assignable...], "canAssign":true}
 * POST /api/users                  userId, roleId: give that user that role
 * </pre>
 * Rules, enforced here and never only in the page:
 * <ul>
 *   <li>Listing needs USER_VIEW; changing a role needs USER_ASSIGN_ROLE and the X-Requested-With header.</li>
 *   <li>You cannot change your own role (so nobody demotes themselves by accident, or promotes themselves).</li>
 *   <li>Unless you are an admin you can only move people between roles that hold nothing you do not hold
 *       yourself (see {@link Auth#outranks}), so a role manager cannot create an admin.</li>
 *   <li>The last admin cannot be moved out of ADMIN.</li>
 *   <li>The person is told about the change in a live notification. Their next request already uses the
 *       new role, because permissions are read from the database every time.</li>
 * </ul>
 * Passwords are never included.
 */
@WebServlet("/api/users")
public class UserServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(UserServlet.class.getName());

    private final UserRepository users = new UserRepository();
    private final RoleRepository roles = new RoleRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User viewer = Auth.currentUser(req, users);
            if (viewer == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.can(viewer, PermissionType.USER_VIEW)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            boolean canAssign = Auth.can(viewer, PermissionType.USER_ASSIGN_ROLE);

            List<User> list = users.findAllActiveOrdered();
            StringBuilder out = new StringBuilder("{\"users\":[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",").append(toJson(list.get(i), viewer, canAssign));
            }
            out.append("],\"canAssign\":").append(canAssign).append(",\"roles\":[");
            if (canAssign) {
                boolean first = true;
                for (Role r : roles.findAll()) {
                    if (Auth.outranks(viewer, r)) { // only the roles this person may hand out
                        out.append(first ? "" : ",").append("{\"id\":").append(r.getId())
                           .append(",\"name\":").append(Json.quote(r.getName())).append('}');
                        first = false;
                    }
                }
            }
            out.append("]}");
            Api.json(resp, HttpServletResponse.SC_OK, out.toString());
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        try {
            User actor = Auth.currentUser(req, users);
            if (actor == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.can(actor, PermissionType.USER_ASSIGN_ROLE) || !Auth.isAjax(req)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }

            Long userId = Api.parseId(req.getParameter("userId"));
            Optional<User> target = userId == null ? Optional.<User>empty() : users.findById(userId);
            if (!target.isPresent()) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "User not found.");
                return;
            }
            Long roleId = Api.parseId(req.getParameter("roleId"));
            Optional<Role> newRole = roleId == null ? Optional.<Role>empty() : roles.findById(roleId);
            if (!newRole.isPresent()) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Choose an existing role.");
                return;
            }

            User user = target.get();
            Role role = newRole.get();
            Role oldRole = user.getRole();
            if (user.getId().equals(actor.getId())) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "You cannot change your own role.");
                return;
            }
            if (!Auth.outranks(actor, oldRole) || !Auth.outranks(actor, role)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN,
                        "You can only move people between roles that do not hold permissions you lack.");
                return;
            }
            if (oldRole.getId().equals(role.getId())) {
                Api.json(resp, HttpServletResponse.SC_OK, toJson(user, actor, true)); // nothing to do
                return;
            }
            if (UserType.ADMIN.name().equals(oldRole.getName())
                    && users.countActiveByRoleName(UserType.ADMIN.name()) <= 1) {
                Api.error(resp, HttpServletResponse.SC_CONFLICT, "This is the last admin. Make someone else an admin first.");
                return;
            }

            user.setRole(role);
            User saved = users.save(user);
            NotificationService.notifyUserQuietly(saved.getId(), NotificationType.USER, "Your role changed",
                    actor.getFirstName() + " " + actor.getLastName() + " changed your role from "
                    + oldRole.getName().toLowerCase() + " to " + role.getName().toLowerCase() + ".", "dashboard.html");
            Api.json(resp, HttpServletResponse.SC_OK, toJson(saved, actor, true));
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    /** {@code canChange} tells the page whether to offer the role dropdown for this row; the server re-checks. */
    private static String toJson(User u, User viewer, boolean canAssign) {
        boolean self = u.getId().equals(viewer.getId());
        boolean canChange = canAssign && !self && Auth.outranks(viewer, u.getRole());
        return "{\"id\":" + u.getId()
                + ",\"firstName\":" + Json.quote(u.getFirstName())
                + ",\"lastName\":" + Json.quote(u.getLastName())
                + ",\"username\":" + Json.quote(u.getUsername())
                + ",\"email\":" + Json.quote(u.getEmail())
                + ",\"roleId\":" + u.getRole().getId()
                + ",\"role\":" + Json.quote(u.getRole().getName())
                + ",\"dateCreated\":" + Json.quote(String.valueOf(u.getDateCreated()))
                + ",\"self\":" + self
                + ",\"canChange\":" + canChange + "}";
    }
}
