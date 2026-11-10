package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.Course;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserType;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.security.JwtService;
import java.util.OptionalLong;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

/** Small helpers for servlets that need to know who is signed in. */
final class Auth {

    private Auth() {
    }

    /** Request attribute where the resolved user is cached, so one request hits the database once. */
    private static final String USER_ATTRIBUTE = "lms.currentUser";

    /**
     * The signed-in, not-deleted user, or null. Two ways in, always checked against the database
     * (so role changes and deletions apply immediately):
     * <ul>
     *   <li>{@code Authorization: Bearer <JWT>} - for API clients (see TokenServlet). If this
     *       header is present it alone decides: a bad token is "not signed in", the session
     *       is not consulted.</li>
     *   <li>the HTTP session created by the login form - for the browser pages.</li>
     * </ul>
     */
    static User currentUser(HttpServletRequest req, UserRepository users) {
        Object cached = req.getAttribute(USER_ATTRIBUTE);
        if (cached instanceof User) {
            return (User) cached;
        }
        User user = resolveUser(req, users);
        if (user != null) {
            req.setAttribute(USER_ATTRIBUTE, user);
        }
        return user;
    }

    private static User resolveUser(HttpServletRequest req, UserRepository users) {
        String token = bearerToken(req);
        if (token != null) {
            OptionalLong id = JwtService.verify(token);
            return id.isPresent() ? users.findById(id.getAsLong()).orElse(null) : null;
        }
        HttpSession session = req.getSession(false);
        Object id = session == null ? null : session.getAttribute(LoginServlet.SESSION_USER_ID);
        return id instanceof Long ? users.findById((Long) id).orElse(null) : null;
    }

    /** The token from an "Authorization: Bearer ..." header, or null if there is no such header. */
    static String bearerToken(HttpServletRequest req) {
        String header = req.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return header.substring(7).trim();
        }
        return null;
    }

    static boolean isAdmin(User user) {
        return UserType.ADMIN.name().equals(user.getRole().getName());
    }

    /** Admins and teachers manage course content. */
    static boolean isManager(User user) {
        return isAdmin(user) || UserType.TEACHER.name().equals(user.getRole().getName());
    }

    static boolean isTeacher(User user) {
        return UserType.TEACHER.name().equals(user.getRole().getName());
    }

    /** Whether a user may see a course: admins all, everyone else published ones, owners their own. */
    static boolean canView(User user, Course course) {
        return isAdmin(user) || course.isPublished() || course.isOwnedBy(user);
    }

    /** Whether a user may edit or delete a course: admins any, teachers only their own. */
    static boolean canEdit(User user, Course course) {
        return isAdmin(user) || (isTeacher(user) && course.isOwnedBy(user));
    }

    /**
     * Cheap CSRF guard for state-changing requests: browsers will not let another
     * site add this header to a request without our permission (CORS preflight).
     * jQuery sends it automatically on same-origin AJAX calls.
     * Requests authenticated by a Bearer token are exempt: browsers never attach that header
     * on their own, so it cannot be forged cross-site (and with a Bearer header the session
     * is ignored, see {@link #currentUser}). Call this only after {@code currentUser} succeeded.
     */
    static boolean isAjax(HttpServletRequest req) {
        return "XMLHttpRequest".equals(req.getHeader("X-Requested-With")) || bearerToken(req) != null;
    }
}
