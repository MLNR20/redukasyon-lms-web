package com.mycompany.lms_redukasyon.services;

import com.mycompany.lms_redukasyon.models.Award;
import com.mycompany.lms_redukasyon.models.AwardCriteria;
import com.mycompany.lms_redukasyon.models.NotificationType;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserAward;
import com.mycompany.lms_redukasyon.repositories.AwardRepository;
import com.mycompany.lms_redukasyon.repositories.LiveRowRules;
import com.mycompany.lms_redukasyon.repositories.QuizAttemptRepository;
import com.mycompany.lms_redukasyon.repositories.UserAwardRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.security.AccessRules;
import jakarta.persistence.PersistenceException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Awards (badges): the catalogue, managing it, granting manual awards, and granting the automatic ones.
 * Changes need AWARD_MANAGE, granting needs AWARD_GRANT; refusals are thrown as {@link ServiceException}.
 *
 * <p>Automatic granting is static and safe to call as often as you like: an award is given once (the
 * table has a unique key on user + award, and a lost race is simply ignored), so the Awards page and the
 * quiz result can both call it, and a student who already qualified for an award before it existed gets
 * it the next time they look.
 */
public class AwardService {

    public static final int MAX_THRESHOLD = 1_000_000;

    private static final Logger LOG = Logger.getLogger(AwardService.class.getName());
    private static final Pattern ICON = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    private static final int MAX_NAME = 100;
    private static final int MAX_TEXT = 255;
    private static final String NOT_FOUND = "Award not found.";

    private static final AwardRepository AWARDS = new AwardRepository();
    private static final UserAwardRepository USER_AWARDS = new UserAwardRepository();
    private static final QuizAttemptRepository ATTEMPTS = new QuizAttemptRepository();
    private static final UserRepository USERS = new UserRepository();

    /** One award as a particular viewer sees it. */
    public static final class AwardDetails {
        public final Award award;
        /** The viewer's copy of it, or null if they have not earned it. */
        public final UserAward earned;
        /** The viewer's progress towards it, never above the threshold. */
        public final int current;
        /** How many people earned it; null unless the viewer manages awards (or nobody has it). */
        public final Long earnedCount;

        private AwardDetails(Award award, UserAward earned, int current, Long earnedCount) {
            this.award = award;
            this.earned = earned;
            this.current = current;
            this.earnedCount = earnedCount;
        }
    }

    /** Everything the Awards page needs. */
    public static final class Catalogue {
        public final List<AwardDetails> awards = new ArrayList<>();
        /** Who the viewer may grant a manual award to; empty unless they may grant. */
        public final List<User> recipients = new ArrayList<>();
        public final boolean canManage;
        public final boolean canGrant;

        private Catalogue(boolean canManage, boolean canGrant) {
            this.canManage = canManage;
            this.canGrant = canGrant;
        }
    }

    // ------------------------------------------------------------------ read

    public boolean canManage(User user) {
        return AccessRules.can(user, PermissionType.AWARD_MANAGE);
    }

    /** Every live award with the viewer's progress. Also grants any the viewer already qualifies for. */
    public Catalogue catalogue(User viewer) {
        evaluateQuietly(viewer);
        Catalogue catalogue = new Catalogue(canManage(viewer), AccessRules.can(viewer, PermissionType.AWARD_GRANT));
        catalogue.awards.addAll(details(viewer, AWARDS.findAll()));
        if (catalogue.canGrant) {
            for (User u : USERS.findAllActiveOrdered()) {
                if (!u.getId().equals(viewer.getId())) {
                    catalogue.recipients.add(u);
                }
            }
        }
        return catalogue;
    }

    public AwardDetails get(User viewer, Long id) {
        evaluateQuietly(viewer);
        List<Award> one = new ArrayList<>();
        one.add(find(id));
        return details(viewer, one).get(0);
    }

    // ------------------------------------------------------------------ create / update / retire

    public Award create(User actor, String name, String description, String icon, AwardCriteria criteria,
            Integer threshold) {
        requireManage(actor);
        return save(new Award(), name, description, icon, criteria, threshold);
    }

    public Award update(User actor, Long id, String name, String description, String icon, AwardCriteria criteria,
            Integer threshold) {
        requireManage(actor);
        return save(find(id), name, description, icon, criteria, threshold);
    }

    /** Soft delete: the award disappears for everyone and its name can be used again. */
    public void retire(User actor, Long id) {
        requireManage(actor);
        if (id == null || !AWARDS.softDelete(id)) {
            throw ServiceException.notFound(NOT_FOUND);
        }
    }

    // ------------------------------------------------------------------ grant by hand

    public void grant(User actor, Long awardId, Long userId, String note) {
        if (!AccessRules.can(actor, PermissionType.AWARD_GRANT)) {
            throw ServiceException.forbidden("Not allowed.");
        }
        Award award = find(awardId);
        if (!award.isManual()) {
            throw ServiceException.badRequest("That award is earned automatically; it cannot be granted by hand.");
        }
        Optional<User> recipient = userId == null ? Optional.<User>empty() : USERS.findById(userId);
        if (!recipient.isPresent()) {
            throw ServiceException.notFound("User not found.");
        }
        if (recipient.get().getId().equals(actor.getId())) {
            throw ServiceException.badRequest("You cannot grant an award to yourself.");
        }
        if (note.length() > MAX_TEXT) {
            throw ServiceException.badRequest("The note is too long.");
        }
        String alreadyHas = "They already have this award.";
        if (USER_AWARDS.exists(recipient.get().getId(), award.getId())) {
            throw ServiceException.conflict(alreadyHas);
        }
        try {
            USER_AWARDS.save(new UserAward(recipient.get(), award, actor, note.isEmpty() ? null : note));
        } catch (PersistenceException e) { // two people granting at the same moment
            throw ServiceException.conflict(alreadyHas);
        }
        NotificationService.notifyUserQuietly(recipient.get().getId(), NotificationType.AWARD,
                "Award received: " + award.getName(),
                actor.getFirstName() + " " + actor.getLastName() + " gave you the award \"" + award.getName() + "\"."
                + (note.isEmpty() ? "" : " " + note), "awards.html");
    }

    // ------------------------------------------------------------------ automatic granting

    /** How much of the criterion the student has so far. */
    static int currentValue(AwardCriteria criteria, ProgressionService.Stats s) {
        switch (criteria) {
            case QUIZZES_PASSED:
                return s.passedQuizzes;
            case PERFECT_SCORES:
                return s.perfectScores;
            case COURSES_COMPLETED:
                return s.coursesCompleted;
            case LEVEL_REACHED:
                return s.level;
            default:
                return 0;
        }
    }

    /**
     * Gives {@code user} every automatic award they now qualify for and tells them about each one.
     *
     * @return the awards granted just now (empty if none)
     */
    public static List<Award> evaluate(User user) {
        List<Award> granted = new ArrayList<>();
        ProgressionService.Stats stats = ProgressionService.computeFor(user.getId(), ATTEMPTS);

        Set<Long> have = new HashSet<>();
        for (UserAward ua : USER_AWARDS.findByUser(user.getId())) {
            have.add(ua.getAward().getId());
        }
        for (Award a : AWARDS.findAll()) {
            if (a.isManual() || have.contains(a.getId()) || currentValue(a.getCriteria(), stats) < a.getThreshold()) {
                continue;
            }
            try {
                if (!USER_AWARDS.exists(user.getId(), a.getId())) {
                    USER_AWARDS.save(new UserAward(user, a, null, null));
                    granted.add(a);
                    NotificationService.notifyUserQuietly(user.getId(), NotificationType.AWARD,
                            "Award earned: " + a.getName(), a.getDescription() == null ? "" : a.getDescription(), "awards.html");
                }
            } catch (RuntimeException e) {
                LOG.log(Level.FINE, "Award " + a.getCode() + " was granted at the same moment; ignoring", e);
            }
        }
        return granted;
    }

    /** Same, but never throws: a failed award check must not break the quiz result it follows. */
    public static List<Award> evaluateQuietly(User user) {
        try {
            return evaluate(user);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not check awards", e);
            return new ArrayList<>();
        }
    }

    // ------------------------------------------------------------------ helpers

    private List<AwardDetails> details(User viewer, List<Award> list) {
        ProgressionService.Stats stats = ProgressionService.computeFor(viewer.getId(), ATTEMPTS);
        Map<Long, UserAward> earned = new HashMap<>();
        for (UserAward ua : USER_AWARDS.findByUser(viewer.getId())) {
            earned.put(ua.getAward().getId(), ua);
        }
        Map<Long, Long> counts = canManage(viewer) ? USER_AWARDS.countByAward() : new HashMap<Long, Long>();

        List<AwardDetails> out = new ArrayList<>();
        for (Award a : list) {
            int current = a.isManual() ? 0 : Math.min(currentValue(a.getCriteria(), stats), a.getThreshold());
            out.add(new AwardDetails(a, earned.get(a.getId()), current, counts.get(a.getId())));
        }
        return out;
    }

    private Award find(Long id) {
        Optional<Award> award = id == null ? Optional.<Award>empty() : AWARDS.findById(id);
        if (!award.isPresent()) {
            throw ServiceException.notFound(NOT_FOUND);
        }
        return award.get();
    }

    private void requireManage(User actor) {
        if (!canManage(actor)) {
            throw ServiceException.forbidden("Not allowed.");
        }
    }

    private Award save(Award award, String name, String description, String icon, AwardCriteria criteria,
            Integer threshold) {
        String iconName = icon.isEmpty() ? "award" : icon.toLowerCase(Locale.ROOT);
        if (criteria == null) {
            throw ServiceException.badRequest("Choose how the award is earned.");
        }
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw ServiceException.badRequest("Give the award a name (up to " + MAX_NAME + " characters).");
        }
        if (description.length() > MAX_TEXT) {
            throw ServiceException.badRequest("The description is too long.");
        }
        if (iconName.length() > 40 || !ICON.matcher(iconName).matches()) {
            throw ServiceException.badRequest("The icon must be a Lucide icon name such as trophy or star.");
        }
        if (criteria.isAutomatic() && (threshold == null || threshold < 1 || threshold > MAX_THRESHOLD)) {
            throw ServiceException.badRequest("Enter how many are needed (1 or more).");
        }

        boolean isNew = award.getId() == null;
        award.setName(name);
        award.setDescription(description.isEmpty() ? null : description);
        award.setIcon(iconName);
        award.setCriteria(criteria);
        award.setThreshold(criteria.isAutomatic() ? threshold : 0);
        if (isNew) {
            award.setCode(uniqueCode(name));
        }
        try {
            return AWARDS.saveWithUniqueName(award);
        } catch (LiveRowRules.NameTakenException e) {
            throw ServiceException.conflict("An award with that name already exists.");
        }
    }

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
        for (int n = 2; AWARDS.findByCodeIncludingDeleted(code).isPresent(); n++) {
            code = base + "_" + n;
        }
        return code;
    }
}
