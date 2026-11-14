package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.Award;
import com.mycompany.lms_redukasyon.models.AwardCriteria;
import com.mycompany.lms_redukasyon.models.NotificationType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserAward;
import com.mycompany.lms_redukasyon.repositories.AwardRepository;
import com.mycompany.lms_redukasyon.repositories.QuizAttemptRepository;
import com.mycompany.lms_redukasyon.repositories.UserAwardRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Grants the automatic awards a student has earned. Safe to call as often as you like: an award is
 * given once (the table has a unique key on user + award, and a lost race is simply ignored), so the
 * Awards page and the quiz result can both call it, and a student who already qualified for an award
 * before it existed gets it the next time they look.
 */
final class AwardService {

    private static final Logger LOG = Logger.getLogger(AwardService.class.getName());

    private static final AwardRepository AWARDS = new AwardRepository();
    private static final UserAwardRepository USER_AWARDS = new UserAwardRepository();
    private static final QuizAttemptRepository ATTEMPTS = new QuizAttemptRepository();

    private AwardService() {
    }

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
    static List<Award> evaluate(User user) {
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
    static List<Award> evaluateQuietly(User user) {
        try {
            return evaluate(user);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not check awards", e);
            return new ArrayList<>();
        }
    }
}
