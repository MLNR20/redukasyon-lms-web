package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.Award;
import com.mycompany.lms_redukasyon.models.AwardCriteria;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserAward;
import com.mycompany.lms_redukasyon.services.AwardService;
import com.mycompany.lms_redukasyon.services.AwardService.AwardDetails;
import com.mycompany.lms_redukasyon.services.AwardService.Catalogue;
import com.mycompany.lms_redukasyon.util.Json;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Awards (badges): the catalogue, what the signed-in user has earned, and managing both.
 * <pre>
 * GET    /api/awards                 every award with the caller's progress towards it
 *                                    {"awards":[...], "canManage":.., "canGrant":.., "criteria":[...], "recipients":[...]}
 * GET    /api/awards?id=3            one award
 * POST   /api/awards                 create (no id) or update (id) an award        - needs AWARD_MANAGE
 * POST   /api/awards?action=grant    awardId, userId, note: grant a MANUAL award   - needs AWARD_GRANT
 * DELETE /api/awards?id=3            retire an award (soft delete)                 - needs AWARD_MANAGE
 * </pre>
 * Names are unique among live awards (409 otherwise); retiring an award frees its name.
 * Automatic awards are granted by {@link AwardService}; opening this page also grants any the caller already
 * qualifies for. Writes need the X-Requested-With header (cross-site request guard).
 */
@WebServlet("/api/awards")
public class AwardServlet extends ApiServlet {

    private final AwardService awards = new AwardService();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        read(req, resp, user -> {
            if (req.getParameter("id") != null) {
                AwardDetails one = awards.get(user, Api.parseId(req.getParameter("id")));
                Api.json(resp, HttpServletResponse.SC_OK, toJson(one, awards.canManage(user)));
                return;
            }
            Api.json(resp, HttpServletResponse.SC_OK, toJson(awards.catalogue(user)));
        });
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        write(req, resp, user -> {
            if ("grant".equals(req.getParameter("action"))) {
                awards.grant(user, Api.parseId(req.getParameter("awardId")), Api.parseId(req.getParameter("userId")),
                        Api.trim(req.getParameter("note")));
                Api.json(resp, HttpServletResponse.SC_CREATED, "{\"granted\":true}");
            } else {
                save(req, resp, user);
            }
        });
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        write(req, resp, user -> {
            awards.retire(user, Api.parseId(req.getParameter("id")));
            Api.json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        });
    }

    private void save(HttpServletRequest req, HttpServletResponse resp, User user) throws IOException {
        String idParam = req.getParameter("id");
        String name = Api.trim(req.getParameter("name"));
        String description = Api.trim(req.getParameter("description"));
        String icon = Api.trim(req.getParameter("icon"));
        AwardCriteria criteria = parseCriteria(req.getParameter("criteria"));
        Integer threshold = Api.parseInt(req.getParameter("threshold"), 1, AwardService.MAX_THRESHOLD);

        boolean isNew = Api.isBlank(idParam);
        Award saved = isNew
                ? awards.create(user, name, description, icon, criteria, threshold)
                : awards.update(user, Api.parseId(idParam), name, description, icon, criteria, threshold);
        StringBuilder out = new StringBuilder();
        appendAward(out, saved, null, 0);
        Api.json(resp, isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK,
                out.append(",\"earnedCount\":0}").toString());
    }

    private static AwardCriteria parseCriteria(String s) {
        try {
            return AwardCriteria.valueOf(Api.trim(s).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ JSON

    private static String toJson(Catalogue c) {
        StringBuilder out = new StringBuilder("{\"awards\":[");
        for (int i = 0; i < c.awards.size(); i++) {
            out.append(i == 0 ? "" : ",").append(toJson(c.awards.get(i), c.canManage));
        }
        out.append("],\"canManage\":").append(c.canManage).append(",\"canGrant\":").append(c.canGrant);
        out.append(",\"criteria\":[");
        boolean first = true;
        for (AwardCriteria criteria : AwardCriteria.values()) {
            out.append(first ? "" : ",").append("{\"code\":").append(Json.quote(criteria.name()))
               .append(",\"label\":").append(Json.quote(criteria.getLabel()))
               .append(",\"manual\":").append(!criteria.isAutomatic()).append('}');
            first = false;
        }
        out.append("],\"recipients\":[");
        List<User> recipients = c.recipients;
        for (int i = 0; i < recipients.size(); i++) {
            User u = recipients.get(i);
            out.append(i == 0 ? "" : ",").append("{\"id\":").append(u.getId())
               .append(",\"name\":").append(Json.quote(u.getFirstName() + " " + u.getLastName()))
               .append(",\"username\":").append(Json.quote(u.getUsername())).append('}');
        }
        return out.append("]}").toString();
    }

    private static String toJson(AwardDetails d, boolean forManager) {
        StringBuilder sb = new StringBuilder();
        appendAward(sb, d.award, d.earned, d.current);
        if (forManager) {
            sb.append(",\"earnedCount\":").append(d.earnedCount == null ? 0 : d.earnedCount);
        }
        return sb.append('}').toString();
    }

    /** Writes the award's fields, leaving the object open for the caller to add to and close. */
    private static void appendAward(StringBuilder sb, Award a, UserAward earned, int current) {
        sb.append("{\"id\":").append(a.getId());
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
    }
}
