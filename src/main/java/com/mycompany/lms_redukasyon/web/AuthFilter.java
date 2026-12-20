package com.mycompany.lms_redukasyon.web;

import java.io.IOException;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.annotation.WebFilter;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

/**
 * Pages that need a signed-in user. Add more URL patterns here as pages are added.
 * Anyone without a session is sent to the login page.
 */
@WebFilter(urlPatterns = {"/dashboard.html", "/courses.html", "/course.html", "/course-form.html", "/module-form.html", "/content-form.html", "/quiz.html", "/quiz-form.html", "/notifications.html", "/audit-logs.html", "/progression.html", "/awards.html", "/goals.html", "/roles.html", "/users.html"})
public class AuthFilter implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        HttpSession session = req.getSession(false);
        boolean signedIn = session != null && session.getAttribute(LoginServlet.SESSION_USER_ID) != null;
        if (!signedIn) {
            resp.sendRedirect(req.getContextPath() + "/login.html");
            return;
        }
        // Stop the browser showing a cached copy after sign-out (back button).
        resp.setHeader("Cache-Control", "no-store");
        chain.doFilter(request, response);
    }
}
