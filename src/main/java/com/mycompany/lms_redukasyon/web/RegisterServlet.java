package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.NotificationType;
import com.mycompany.lms_redukasyon.models.Role;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.RoleRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.security.PasswordHasher;
import jakarta.persistence.PersistenceException;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.Optional;
import java.util.regex.Pattern;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Handles the public registration form (register.html posts to "register").
 * The chosen role must exist, must not be soft-deleted and must be flagged
 * {@code selfRegistrable}, so nobody can sign themselves up as ADMIN.
 * A plain servlet so it runs on Tomcat as well as full Jakarta EE servers.
 */
@WebServlet("/register")
public class RegisterServlet extends HttpServlet {

    private static final int MIN_PASSWORD_LENGTH = 8;
    /** Deliberately simple: something@something.tld, no spaces. The real check is a confirmation email. */
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final UserRepository users = new UserRepository();
    private final RoleRepository roles = new RoleRepository();

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        String firstName = trim(req.getParameter("firstName"));
        String lastName = trim(req.getParameter("lastName"));
        String username = trim(req.getParameter("username"));
        String email = trim(req.getParameter("email")).toLowerCase();
        String roleName = trim(req.getParameter("userType")).toUpperCase();
        String password = req.getParameter("password");
        String confirmPassword = req.getParameter("confirmPassword");

        if (firstName.isEmpty() || lastName.isEmpty() || username.isEmpty()) {
            fail(req, resp, "Please fill in your name and username.");
            return;
        }
        if (firstName.length() > 100 || lastName.length() > 100 || username.length() > 50) {
            fail(req, resp, "One of the fields is too long.");
            return;
        }
        if (email.length() > 255 || !EMAIL.matcher(email).matches()) {
            fail(req, resp, "Please enter a valid email address.");
            return;
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            fail(req, resp, "Password must be at least " + MIN_PASSWORD_LENGTH + " characters.");
            return;
        }
        if (!password.equals(confirmPassword)) {
            fail(req, resp, "Passwords do not match.");
            return;
        }

        Optional<Role> role = roles.findByName(roleName);
        if (!role.isPresent() || !role.get().isSelfRegistrable()) {
            fail(req, resp, "That role is not available for registration.");
            return;
        }
        // Includes soft-deleted accounts: they still hold the unique username.
        if (users.findByUsernameIncludingDeleted(username).isPresent()) {
            fail(req, resp, "That username is already taken.");
            return;
        }

        if (users.findByEmailIncludingDeleted(email).isPresent()) {
            fail(req, resp, "That email is already registered.");
            return;
        }

        try {
            User created = users.save(new User(firstName, lastName, username, email, PasswordHasher.hash(password), role.get()));
            // Admins hear about it live. Plain text only; never throws.
            NotificationService.notifyAdminsQuietly(created.getId(), NotificationType.USER,
                    "New " + role.get().getName().toLowerCase() + " registered",
                    firstName + " " + lastName + " (@" + username + ") signed up as " + role.get().getName().toLowerCase() + ".",
                    null);
        } catch (PersistenceException e) {
            // e.g. two people registering the same username at the same moment
            fail(req, resp, "Could not create the account. Try a different username.");
            return;
        }
        resp.sendRedirect(req.getContextPath() + "/login.html?registered=1");
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static void fail(HttpServletRequest req, HttpServletResponse resp, String message) throws IOException {
        resp.sendRedirect(req.getContextPath() + "/register.html?error=" + URLEncoder.encode(message, "UTF-8"));
    }
}
