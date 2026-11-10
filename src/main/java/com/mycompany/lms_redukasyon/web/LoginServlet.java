package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.security.PasswordHasher;
import java.io.IOException;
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

    /**
     * Verified against when the username does not exist, so a wrong username and a
     * wrong password take the same time and cannot be told apart.
     */
    private static final String DUMMY_HASH = PasswordHasher.hash("not-a-real-password");

    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.sendRedirect(req.getContextPath() + "/login.html");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        String username = req.getParameter("username") == null ? "" : req.getParameter("username").trim();
        String password = req.getParameter("password") == null ? "" : req.getParameter("password");

        User user = null;
        try {
            if (!username.isEmpty() && username.length() <= 50) {
                user = users.findByUsername(username).orElse(null);
            }
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Login lookup failed", e);
            resp.sendRedirect(req.getContextPath() + "/login.html?error=server");
            return;
        }

        boolean passwordOk = PasswordHasher.verify(password, user != null ? user.getPassword() : DUMMY_HASH);
        if (user == null || !passwordOk) {
            resp.sendRedirect(req.getContextPath() + "/login.html?error=invalid");
            return;
        }

        // Start a fresh session so a session id set before login can never be reused (session fixation).
        HttpSession old = req.getSession(false);
        if (old != null) {
            old.invalidate();
        }
        req.getSession(true).setAttribute(SESSION_USER_ID, user.getId());
        resp.sendRedirect(req.getContextPath() + "/dashboard.html");
    }
}
