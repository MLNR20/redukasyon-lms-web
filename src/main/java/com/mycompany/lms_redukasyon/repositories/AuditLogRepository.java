package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.AuditLog;
import java.util.List;

/**
 * The audit trail is append-only: use {@link #save(AuditLog)} to add a line and the finders to read.
 * Soft delete and restore are switched off on purpose.
 */
public class AuditLogRepository extends GenericRepository<AuditLog> {

    public AuditLogRepository() {
        super(AuditLog.class);
    }

    /** The newest entries, newest first. {@code page} is zero-based. */
    public List<AuditLog> findRecent(int page, int size) {
        return inEntityManager(em -> em.createQuery(
                "SELECT a FROM AuditLog a ORDER BY a.id DESC", AuditLog.class)
                .setFirstResult(Math.max(page, 0) * Math.max(size, 1))
                .setMaxResults(Math.max(size, 1))
                .getResultList());
    }

    /** The newest entries made by one user, newest first. */
    public List<AuditLog> findRecentByUser(Long userId, int limit) {
        return inEntityManager(em -> em.createQuery(
                "SELECT a FROM AuditLog a WHERE a.userId = :userId ORDER BY a.id DESC", AuditLog.class)
                .setParameter("userId", userId)
                .setMaxResults(Math.max(1, limit))
                .getResultList());
    }

    @Override
    public boolean softDelete(Long id) {
        throw new UnsupportedOperationException("Audit logs cannot be deleted.");
    }

    @Override
    public boolean restore(Long id) {
        throw new UnsupportedOperationException("Audit logs cannot be changed.");
    }
}
