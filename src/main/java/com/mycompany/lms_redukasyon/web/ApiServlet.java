package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.services.ServiceException;
import java.io.IOException;
import java.util.logging.Logger;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * What every signed-in JSON endpoint does around its own work: find the user, guard writes against
 * cross-site requests, and turn a refusal from a service into an error answer.
 */
abstract class ApiServlet extends HttpServlet {

    private final UserRepository users = new UserRepository();

    /** The work of one request, for a signed-in user. */
    interface Action {
        void run(User user) throws IOException;
    }

    /** A request that changes nothing: needs a signed-in user. */
    final void read(HttpServletRequest req, HttpServletResponse resp, Action action) throws IOException {
        handle(req, resp, false, action);
    }

    /** A request that changes something: also needs the X-Requested-With header (or a Bearer token). */
    final void write(HttpServletRequest req, HttpServletResponse resp, Action action) throws IOException {
        req.setCharacterEncoding("UTF-8");
        handle(req, resp, true, action);
    }

    private void handle(HttpServletRequest req, HttpServletResponse resp, boolean changes, Action action)
            throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (changes && !Auth.isAjax(req)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            action.run(user);
        } catch (ServiceException e) {
            Api.error(resp, e.getStatus(), e.getMessage());
        } catch (RuntimeException e) {
            Api.serverError(Logger.getLogger(getClass().getName()), resp, e);
        }
    }
}
