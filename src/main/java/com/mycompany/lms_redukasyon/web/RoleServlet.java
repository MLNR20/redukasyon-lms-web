package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.Role;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserType;
import com.mycompany.lms_redukasyon.repositories.PermissionRepository;
import com.mycompany.lms_redukasyon.repositories.RoleRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Roles and what each may do (their permissions).
 * <pre>
 * GET    /api/roles             {"roles":[...], "permissions":[...catalogue...], "canManage":true}
 * POST   /api/roles             create (no id) or update (id): name, description, selfRegistrable, permission (repeat)
 * DELETE /api/roles?id=5        soft delete
 * </pre>
 * Rules, enforced here and never only in the page:
 * <ul>
 *   <li>Reading needs ROLE_VIEW; creating, editing and deleting need ROLE_MANAGE (and the
 *       X-Requested-With header, the cross-site request guard).</li>
 *   <li>The built-in roles (ADMIN, TEACHER, STUDENT) cannot be renamed or deleted. ADMIN always holds
 *       every permission and can never be self-registrable, so an admin cannot lock the system out.</li>
 *   <li>A role people can pick when registering ("selfRegistrable") may not hold a privileged permission,
 *       otherwise anybody could sign up into it.</li>
 *   <li>Unless you are an admin you cannot hand out a permission you do not hold yourself, nor edit a role
 *       that holds permissions you lack, and you cannot take ROLE_MANAGE away from your own role.</li>
 *   <li>A role that still has people in it cannot be deleted.</li>
 * </ul>
 */
@WebServlet("/api/roles")
public class RoleServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(RoleServlet.class.getName());
    private static final Pattern NAME = Pattern.compile("^[A-Z][A-Z0-9_]{1,49}$");
    private static final int MAX_DESCRIPTION = 255;

    private final RoleRepository roles = new RoleRepository();
    private final PermissionRepository permissions = new PermissionRepository();
    private final UserRepository users = new UserRepository();

    // ------------------------------------------------------------------ GET

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.can(user, PermissionType.ROLE_VIEW)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            Map<Long, Long> counts = roles.activeUserCounts();
            List<Role> list = roles.findAll();

            StringBuilder out = new StringBuilder("{\"roles\":[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",").append(toJson(list.get(i), counts.get(list.get(i).getId())));
            }
            out.append("],\"permissions\":[");
            boolean first = true;
            for (PermissionType p : PermissionType.values()) {
                out.append(first ? "" : ",")
                   .append("{\"code\":").append(Json.quote(p.name()))
                   .append(",\"group\":").append(Json.quote(p.getGroup()))
                   .append(",\"description\":").append(Json.quote(p.getDescription()))
                   .append(",\"privileged\":").append(p.isPrivileged()).append('}');
                first = false;
            }
            out.append("],\"canManage\":").append(Auth.can(user, PermissionType.ROLE_MANAGE)).append('}');
            Api.json(resp, HttpServletResponse.SC_OK, out.toString());
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ POST (create / update)

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.can(user, PermissionType.ROLE_MANAGE) || !Auth.isAjax(req)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }

            String idParam = req.getParameter("id");
            boolean isNew = Api.isBlank(idParam);
            Role role;
            if (isNew) {
                role = new Role();
            } else {
                Long id = Api.parseId(idParam);
                Optional<Role> found = id == null ? Optional.<Role>empty() : roles.findById(id);
                if (!found.isPresent()) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Role not found.");
                    return;
                }
                role = found.get();
                if (!Auth.outranks(user, role)) {
                    Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "That role holds permissions you do not have.");
                    return;
                }
            }
            boolean isAdminRole = !isNew && UserType.ADMIN.name().equals(role.getName());

            // --- name (built-in roles keep theirs)
            String name = role.getName();
            if (isNew || !role.isSystemRole()) {
                name = normalizeName(req.getParameter("name"));
                if (!NAME.matcher(name).matches()) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST,
                            "Name the role with 2-50 letters, digits or underscores, starting with a letter.");
                    return;
                }
                Optional<Role> clash = roles.findByNameIncludingDeleted(name);
                if (clash.isPresent() && (isNew || !clash.get().getId().equals(role.getId()))) {
                    Api.error(resp, HttpServletResponse.SC_CONFLICT, "A role with that name already exists.");
                    return;
                }
            }

            String description = Api.trim(req.getParameter("description"));
            if (description.length() > MAX_DESCRIPTION) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "The description is too long.");
                return;
            }

            // --- permissions
            Set<PermissionType> wanted = EnumSet.noneOf(PermissionType.class);
            String[] given = req.getParameterValues("permission");
            for (int i = 0; given != null && i < given.length; i++) {
                try {
                    wanted.add(PermissionType.valueOf(given[i].trim()));
                } catch (IllegalArgumentException e) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Unknown permission.");
                    return;
                }
            }
            boolean selfRegistrable = "true".equals(req.getParameter("selfRegistrable"))
                    || "on".equals(req.getParameter("selfRegistrable"));
            if (isAdminRole) {
                wanted = EnumSet.allOf(PermissionType.class); // locked
                selfRegistrable = false;
            }

            if (selfRegistrable) {
                for (PermissionType p : wanted) {
                    if (p.isPrivileged()) {
                        Api.error(resp, HttpServletResponse.SC_BAD_REQUEST,
                                "A role people can pick when registering cannot hold the privileged permission "
                                + p.name() + ". Untick \"Available at registration\" or remove it.");
                        return;
                    }
                }
            }
            for (PermissionType p : wanted) { // no handing out what you do not have
                if (!Auth.can(user, p)) {
                    Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "You cannot grant " + p.name() + ": you do not hold it.");
                    return;
                }
            }
            if (!isNew && user.getRole().getId().equals(role.getId()) && !Auth.isAdmin(user)
                    && !wanted.contains(PermissionType.ROLE_MANAGE)) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST,
                        "You cannot remove role management from your own role.");
                return;
            }

            // --- save
            Set<String> codes = new LinkedHashSet<>();
            for (PermissionType p : wanted) {
                codes.add(p.name());
            }
            role.setName(name);
            role.setDescription(description.isEmpty() ? null : description);
            role.setSelfRegistrable(selfRegistrable);
            if (isNew) {
                role.setSystemRole(false);
            }
            role.getPermissions().clear();
            role.getPermissions().addAll(permissions.findByCodes(codes));
            Role saved = roles.save(role);

            Map<Long, Long> counts = roles.activeUserCounts();
            Api.json(resp, isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK,
                    toJson(saved, counts.get(saved.getId())));
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ DELETE (soft)

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.can(user, PermissionType.ROLE_MANAGE) || !Auth.isAjax(req)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            Long id = Api.parseId(req.getParameter("id"));
            Optional<Role> found = id == null ? Optional.<Role>empty() : roles.findById(id);
            if (!found.isPresent()) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Role not found.");
                return;
            }
            Role role = found.get();
            if (role.isSystemRole()) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Built-in roles cannot be deleted.");
                return;
            }
            if (!Auth.outranks(user, role)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "That role holds permissions you do not have.");
                return;
            }
            Long holders = roles.activeUserCounts().get(role.getId());
            if (holders != null && holders > 0) {
                Api.error(resp, HttpServletResponse.SC_CONFLICT, holders + (holders == 1 ? " person still has" : " people still have")
                        + " this role. Move them to another role first.");
                return;
            }
            roles.softDelete(role);
            Api.json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static String normalizeName(String s) {
        return Api.trim(s).toUpperCase(java.util.Locale.ROOT).replaceAll("[\\s-]+", "_");
    }

    private static String toJson(Role r, Long userCount) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"id\":").append(r.getId());
        sb.append(",\"name\":").append(Json.quote(r.getName()));
        sb.append(",\"description\":").append(Json.quote(r.getDescription() == null ? "" : r.getDescription()));
        sb.append(",\"selfRegistrable\":").append(r.isSelfRegistrable());
        sb.append(",\"system\":").append(r.isSystemRole());
        sb.append(",\"locked\":").append(UserType.ADMIN.name().equals(r.getName()));
        sb.append(",\"userCount\":").append(userCount == null ? 0 : userCount);
        sb.append(",\"permissions\":[");
        boolean first = true;
        for (PermissionType p : PermissionType.values()) {
            if (r.hasPermission(p)) {
                sb.append(first ? "" : ",").append(Json.quote(p.name()));
                first = false;
            }
        }
        return sb.append("]}").toString();
    }
}
