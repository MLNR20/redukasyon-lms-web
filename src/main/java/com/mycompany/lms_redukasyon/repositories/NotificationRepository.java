package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Notification;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Every method that changes a notification takes the acting user's id and only touches that
 * user's own rows, so one user can never read or alter another user's notifications by guessing ids.
 */
public class NotificationRepository extends GenericRepository<Notification> {

    public NotificationRepository() {
        super(Notification.class);
    }

    /** The user's newest active (not dismissed) notifications, newest first. */
    public List<Notification> findRecent(Long userId, int limit) {
        return inEntityManager(em -> em.createQuery(
                "SELECT n FROM Notification n WHERE n.deleted = false AND n.recipient.id = :userId "
              + "ORDER BY n.id DESC", Notification.class)
                .setParameter("userId", userId)
                .setMaxResults(Math.max(1, limit))
                .getResultList());
    }

    public long countUnread(Long userId) {
        return inEntityManager(em -> em.createQuery(
                "SELECT COUNT(n) FROM Notification n WHERE n.deleted = false AND n.seen = false "
              + "AND n.recipient.id = :userId", Long.class)
                .setParameter("userId", userId)
                .getSingleResult());
    }

    /** Marks one of the user's notifications read. False if it is not theirs, gone or already read. */
    public boolean markRead(Long id, Long userId) {
        return inTransaction(em -> em.createQuery(
                "UPDATE Notification n SET n.seen = true, n.readAt = :now "
              + "WHERE n.id = :id AND n.recipient.id = :userId AND n.seen = false AND n.deleted = false")
                .setParameter("now", LocalDateTime.now())
                .setParameter("id", id)
                .setParameter("userId", userId)
                .executeUpdate()) == 1;
    }

    /** Marks all of the user's unread notifications read. Returns how many changed. */
    public int markAllRead(Long userId) {
        return inTransaction(em -> em.createQuery(
                "UPDATE Notification n SET n.seen = true, n.readAt = :now "
              + "WHERE n.recipient.id = :userId AND n.seen = false AND n.deleted = false")
                .setParameter("now", LocalDateTime.now())
                .setParameter("userId", userId)
                .executeUpdate());
    }

    /** Dismisses (soft-deletes) one of the user's notifications. False if it is not theirs or already gone. */
    public boolean dismiss(Long id, Long userId) {
        return inTransaction(em -> em.createQuery(
                "UPDATE Notification n SET n.deleted = true, n.dateDeleted = :now "
              + "WHERE n.id = :id AND n.recipient.id = :userId AND n.deleted = false")
                .setParameter("now", LocalDateTime.now())
                .setParameter("id", id)
                .setParameter("userId", userId)
                .executeUpdate()) == 1;
    }
}
