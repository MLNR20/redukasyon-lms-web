package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.services.AuthService;
import com.mycompany.lms_redukasyon.services.ServiceException;
import java.io.IOException;
import java.net.URLEncoder;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Handles the public registration form (register.html posts to "register"). The rules are in
 * {@link AuthService#register}. A plain servlet so it runs on Tomcat as well as full Jakarta EE servers.
 */
@WebServlet("/register")
public class RegisterServlet extends HttpServlet {

    private final AuthService auth = new AuthService();

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        try {
            auth.register(
                    Api.trim(req.getParameter("firstName")),
                    Api.trim(req.getParameter("lastName")),
                    Api.trim(req.getParameter("username")),
                    Api.trim(req.getParameter("email")).toLowerCase(),
                    Api.trim(req.getParameter("userType")).toUpperCase(),
                    req.getParameter("password"),
                    req.getParameter("confirmPassword"));
        } catch (ServiceException e) {
            resp.sendRedirect(req.getContextPath() + "/register.html?error=" + URLEncoder.encode(e.getMessage(), "UTF-8"));
            return;
        }
        resp.sendRedirect(req.getContextPath() + "/login.html?registered=1");
    }
}
