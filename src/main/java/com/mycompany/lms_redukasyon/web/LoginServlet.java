package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.services.AuthService;
import java.io.IOException;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

/** Handles the login form (login.html). On success the user id is kept in the HTTP session. */
@WebServlet("/login")
public class LoginServlet extends HttpServlet {

    /** Session attribute holding the signed-in user's id. */
    public static final String SESSION_USER_ID = "userId";

    private static final Logger LOG = Logger.getLogger(LoginServlet.class.getName());

    private final AuthService auth = new AuthService();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.sendRedirect(req.getContextPath() + "/login.html");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        String username = Api.trim(req.getParameter("username"));
        String password = req.getParameter("password") == null ? "" : req.getParameter("password");

        Optional<User> user;
        try {
            user = auth.authenticate(username, password);
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Login lookup failed", e);
            resp.sendRedirect(req.getContextPath() + "/login.html?error=server");
            return;
        }
        if (!user.isPresent()) {
            resp.sendRedirect(req.getContextPath() + "/login.html?error=invalid");
            return;
        }

        // Start a fresh session so a session id set before login can never be reused (session fixation).
        HttpSession old = req.getSession(false);
        if (old != null) {
            old.invalidate();
        }
        req.getSession(true).setAttribute(SESSION_USER_ID, user.get().getId());
        resp.sendRedirect(req.getContextPath() + "/dashboard.html");
    }
}
