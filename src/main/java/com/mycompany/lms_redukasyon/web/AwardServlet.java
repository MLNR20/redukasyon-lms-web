package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.Award;
import com.mycompany.lms_redukasyon.models.AwardCriteria;
import com.mycompany.lms_redukasyon.models.NotificationType;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserAward;
import com.mycompany.lms_redukasyon.repositories.AwardRepository;
import com.mycompany.lms_redukasyon.repositories.QuizAttemptRepository;
import com.mycompany.lms_redukasyon.repositories.UserAwardRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import jakarta.persistence.PersistenceException;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Awards (badges): the catalogue, what the signed-in user has earned, and managing both.
 * <pre>
 * GET    /api/awards                 every award with the caller's progress towards it
 *                                    {"awards":[...], "canManage":.., "canGrant":.., "criteria":[...], "recipients":[...]}
 * POST   /api/awards                 create (no id) or update (id) an award        - needs AWARD_MANAGE
 * POST   /api/awards?action=grant    awardId, userId, note: grant a MANUAL award   - needs AWARD_GRANT
 * DELETE /api/awards?id=3            retire an award (soft delete)                 - needs AWARD_MANAGE
 * </pre>
 * Automatic awards are granted by {@link AwardService}; opening this page also grants any the caller already
 * qualifies for. Writes need the X-Requested-With header (cross-site request guard).
 */
@WebServlet("/api/awards")
public class AwardServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(AwardServlet.class.getName());
    private static final Pattern ICON = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    private static final int MAX_NAME = 100;
    private static final int MAX_TEXT = 255;
    private static final int MAX_THRESHOLD = 1_000_000;

    private final AwardRepository awards = new AwardRepository();
    private final UserAwardRepository userAwards = new UserAwardRepository();
    private final QuizAttemptRepository attempts = new QuizAttemptRepository();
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
            AwardService.evaluateQuietly(user);
            ProgressionService.Stats stats = ProgressionService.computeFor(user.getId(), attempts);

            Map<Long, UserAward> earned = new HashMap<>();
            for (UserAward ua : userAwards.findByUser(user.getId())) {
                earned.put(ua.getAward().getId(), ua);
            }
            boolean canManage = Auth.can(user, PermissionType.AWARD_MANAGE);
            boolean canGrant = Auth.can(user, PermissionType.AWARD_GRANT);
            Map<Long, Long> counts = canManage ? userAwards.countByAward() : new HashMap<Long, Long>();

            StringBuilder out = new StringBuilder("{\"awards\":[");
            List<Award> list = awards.findAll();
            for (int i = 0; i < list.size(); i++) {
                Award a = list.get(i);
                UserAward ua = earned.get(a.getId());
                int current = a.isManual() ? 0 : Math.min(AwardService.currentValue(a.getCriteria(), stats), a.getThreshold());
                out.append(i == 0 ? "" : ",").append(toJson(a, ua, current, canManage ? counts.get(a.getId()) : null, canManage));
            }
            out.append("],\"canManage\":").append(canManage).append(",\"canGrant\":").append(canGrant);
            out.append(",\"criteria\":[");
            boolean first = true;
            for (AwardCriteria c : AwardCriteria.values()) {
                out.append(first ? "" : ",").append("{\"code\":").append(Json.quote(c.name()))
                   .append(",\"label\":").append(Json.quote(c.getLabel()))
                   .append(",\"manual\":").append(!c.isAutomatic()).append('}');
                first = false;
            }
            out.append("],\"recipients\":[");
            if (canGrant) {
                first = true;
                for (User u : users.findAllActiveOrdered()) {
                    if (!u.getId().equals(user.getId())) {
                        out.append(first ? "" : ",").append("{\"id\":").append(u.getId())
                           .append(",\"name\":").append(Json.quote(u.getFirstName() + " " + u.getLastName()))
                           .append(",\"username\":").append(Json.quote(u.getUsername())).append('}');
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

    // ------------------------------------------------------------------ POST

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.isAjax(req)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            if ("grant".equals(req.getParameter("action"))) {
                grant(req, resp, user);
            } else {
                save(req, resp, user);
            }
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    private void grant(HttpServletRequest req, HttpServletResponse resp, User actor) throws IOException {
        if (!Auth.can(actor, PermissionType.AWARD_GRANT)) {
            Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
            return;
        }
        Long awardId = Api.parseId(req.getParameter("awardId"));
        Optional<Award> award = awardId == null ? Optional.<Award>empty() : awards.findById(awardId);
        if (!award.isPresent()) {
            Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Award not found.");
            return;
        }
        if (!award.get().isManual()) {
            Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "That award is earned automatically; it cannot be granted by hand.");
            return;
        }
        Long userId = Api.parseId(req.getParameter("userId"));
        Optional<User> recipient = userId == null ? Optional.<User>empty() : users.findById(userId);
        if (!recipient.isPresent()) {
            Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "User not found.");
            return;
        }
        if (recipient.get().getId().equals(actor.getId())) {
            Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "You cannot grant an award to yourself.");
            return;
        }
        String note = Api.trim(req.getParameter("note"));
        if (note.length() > MAX_TEXT) {
            Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "The note is too long.");
            return;
        }
        if (userAwards.exists(recipient.get().getId(), award.get().getId())) {
            Api.error(resp, HttpServletResponse.SC_CONFLICT, "They already have this award.");
            return;
        }
        try {
            userAwards.save(new UserAward(recipient.get(), award.get(), actor, note.isEmpty() ? null : note));
        } catch (PersistenceException e) { // two people granting at the same moment
            Api.error(resp, HttpServletResponse.SC_CONFLICT, "They already have this award.");
            return;
        }
        NotificationService.notifyUserQuietly(recipient.get().getId(), NotificationType.AWARD,
                "Award received: " + award.get().getName(),
                actor.getFirstName() + " " + actor.getLastName() + " gave you the award \"" + award.get().getName() + "\"."
                + (note.isEmpty() ? "" : " " + note), "awards.html");
        Api.json(resp, HttpServletResponse.SC_CREATED, "{\"granted\":true}");
    }

    private void save(HttpServletRequest req, HttpServletResponse resp, User actor) throws IOException {
        if (!Auth.can(actor, PermissionType.AWARD_MANAGE)) {
            Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
            return;
        }
        String idParam = req.getParameter("id");
        boolean isNew = Api.isBlank(idParam);
        Award award;
        if (isNew) {
            award = new Award();
        } else {
            Long id = Api.parseId(idParam);
            Optional<Award> found = id == null ? Optional.<Award>empty() : awards.findById(id);
            if (!found.isPresent()) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Award not found.");
                return;
            }
            award = found.get();
        }

        String name = Api.trim(req.getParameter("name"));
        String description = Api.trim(req.getParameter("description"));
        String icon = Api.trim(req.getParameter("icon")).toLowerCase(Locale.ROOT);
        if (icon.isEmpty()) {
            icon = "award";
        }
        AwardCriteria criteria;
        try {
            criteria = AwardCriteria.valueOf(Api.trim(req.getParameter("criteria")).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Choose how the award is earned.");
            return;
        }
        Integer threshold = criteria.isAutomatic() ? Api.parseInt(req.getParameter("threshold"), 1, MAX_THRESHOLD) : Integer.valueOf(0);

        if (name.isEmpty() || name.length() > MAX_NAME) {
            Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Give the award a name (up to " + MAX_NAME + " characters).");
            return;
        }
        if (description.length() > MAX_TEXT) {
            Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "The description is too long.");
            return;
        }
        if (icon.length() > 40 || !ICON.matcher(icon).matches()) {
            Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "The icon must be a Lucide icon name such as trophy or star.");
            return;
        }
        if (threshold == null) {
            Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Enter how many are needed (1 or more).");
            return;
        }

        award.setName(name);
        award.setDescription(description.isEmpty() ? null : description);
        award.setIcon(icon);
        award.setCriteria(criteria);
        award.setThreshold(threshold);
        if (isNew) {
            award.setCode(uniqueCode(name));
        }
        Award saved = awards.save(award);
        UserAward none = null;
        Api.json(resp, isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK, toJson(saved, none, 0, null, true));
    }

    // ------------------------------------------------------------------ DELETE (retire)

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.can(user, PermissionType.AWARD_MANAGE) || !Auth.isAjax(req)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            Long id = Api.parseId(req.getParameter("id"));
            if (id == null || !awards.softDelete(id)) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Award not found.");
                return;
            }
            Api.json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    /** NAME -> NAME_IN_CAPS, with a number added if the code (retired awards included) is taken. */
    private String uniqueCode(String name) {
        String base = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (base.isEmpty()) {
            base = "AWARD";
        }
        if (base.length() > 50) {
            base = base.substring(0, 50);
        }
        String code = base;
        for (int n = 2; awards.findByCodeIncludingDeleted(code).isPresent(); n++) {
            code = base + "_" + n;
        }
        return code;
    }

    private static String toJson(Award a, UserAward earned, int current, Long earnedCount, boolean forManager) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"id\":").append(a.getId());
        sb.append(",\"code\":").append(Json.quote(a.getCode()));
        sb.append(",\"name\":").append(Json.quote(a.getName()));
        sb.append(",\"description\":").append(Json.quote(a.getDescription() == null ? "" : a.getDescription()));
        sb.append(",\"icon\":").append(Json.quote(a.getIcon()));
        sb.append(",\"criteria\":").append(Json.quote(a.getCriteria().name()));
        sb.append(",\"criteriaLabel\":").append(Json.quote(a.getCriteria().getLabel()));
        sb.append(",\"threshold\":").append(a.getThreshold());
        sb.append(",\"manual\":").append(a.isManual());
        sb.append(",\"current\":").append(current);
        sb.append(",\"earned\":").append(earned != null);
        if (earned != null) {
            sb.append(",\"dateAwarded\":").append(Json.quote(String.valueOf(earned.getDateCreated())));
            sb.append(",\"awardedBy\":").append(earned.getAwardedBy() == null ? "null"
                    : Json.quote(earned.getAwardedBy().getFirstName() + " " + earned.getAwardedBy().getLastName()));
            sb.append(",\"note\":").append(earned.getNote() == null ? "null" : Json.quote(earned.getNote()));
        }
        if (forManager) {
            sb.append(",\"earnedCount\":").append(earnedCount == null ? 0 : earnedCount);
        }
        return sb.append('}').toString();
    }
}
