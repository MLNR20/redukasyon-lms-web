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

    /**
     * The newest entries matching every filter that is not null/blank, newest first.
     *
     * @param username  case-insensitive "contains" on the stored username
     * @param method    exact HTTP method (POST, DELETE...)
     * @param minStatus only entries with at least this HTTP status (400 = failures only)
     */
    public List<AuditLog> findFiltered(String username, String method, Integer minStatus, int limit) {
        return inEntityManager(em -> {
            StringBuilder jpql = new StringBuilder("SELECT a FROM AuditLog a WHERE 1 = 1");
            if (username != null) {
                jpql.append(" AND LOWER(a.username) LIKE :username");
            }
            if (method != null) {
                jpql.append(" AND a.method = :method");
            }
            if (minStatus != null) {
                jpql.append(" AND a.statusCode >= :minStatus");
            }
            jpql.append(" ORDER BY a.id DESC");
            jakarta.persistence.TypedQuery<AuditLog> q = em.createQuery(jpql.toString(), AuditLog.class);
            if (username != null) {
                q.setParameter("username", "%" + username.toLowerCase(java.util.Locale.ROOT) + "%");
            }
            if (method != null) {
                q.setParameter("method", method);
            }
            if (minStatus != null) {
                q.setParameter("minStatus", minStatus);
            }
            return q.setMaxResults(Math.max(1, limit)).getResultList();
        });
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
