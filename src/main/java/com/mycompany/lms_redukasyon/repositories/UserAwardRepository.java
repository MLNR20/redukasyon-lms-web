package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.UserAward;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class UserAwardRepository extends GenericRepository<UserAward> {

    public UserAwardRepository() {
        super(UserAward.class);
    }

    /** What one user has earned (live awards only), newest first. */
    public List<UserAward> findByUser(Long userId) {
        return inEntityManager(em -> em.createQuery(
                "SELECT ua FROM UserAward ua JOIN FETCH ua.award LEFT JOIN FETCH ua.awardedBy "
              + "WHERE ua.deleted = false AND ua.award.deleted = false AND ua.user.id = :userId "
              + "ORDER BY ua.id DESC", UserAward.class)
                .setParameter("userId", userId)
                .getResultList());
    }

    public boolean exists(Long userId, Long awardId) {
        return inEntityManager(em -> em.createQuery(
                "SELECT COUNT(ua) FROM UserAward ua WHERE ua.user.id = :userId AND ua.award.id = :awardId", Long.class)
                .setParameter("userId", userId)
                .setParameter("awardId", awardId)
                .getSingleResult() > 0);
    }

    /** Live awards earned per user (user id -> count), for the class overview. */
    public Map<Long, Long> countByUser() {
        List<Object[]> rows = inEntityManager(em -> em.createQuery(
                "SELECT ua.user.id, COUNT(ua) FROM UserAward ua WHERE ua.deleted = false AND ua.award.deleted = false "
              + "GROUP BY ua.user.id", Object[].class).getResultList());
        return toMap(rows);
    }

    /** How many students earned each live award (award id -> count). */
    public Map<Long, Long> countByAward() {
        List<Object[]> rows = inEntityManager(em -> em.createQuery(
                "SELECT ua.award.id, COUNT(ua) FROM UserAward ua WHERE ua.deleted = false AND ua.award.deleted = false "
              + "GROUP BY ua.award.id", Object[].class).getResultList());
        return toMap(rows);
    }

    private static Map<Long, Long> toMap(List<Object[]> rows) {
        Map<Long, Long> map = new HashMap<>();
        for (Object[] row : rows) {
            map.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return map;
    }
}
