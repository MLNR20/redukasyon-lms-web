package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Activatable;
import com.mycompany.lms_redukasyon.models.BaseEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.TypedQuery;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

/**
 * The rules that only look at live (not soft-deleted) rows:
 * <ul>
 *   <li>a name is unique among live rows, so soft-deleting a row frees its name for re-use;</li>
 *   <li>at most one live row of an {@link Activatable} entity is active.</li>
 * </ul>
 * Every method must be called inside a transaction (see {@code GenericRepository.inTransaction}), and
 * the write that depends on the answer must happen in that same transaction. Each rule first takes a
 * PostgreSQL advisory lock that is held until commit or rollback, so two requests arriving at the same
 * moment are handled one after the other instead of both passing the check.
 */
public final class LiveRowRules {

    /** The name already belongs to another live row. */
    public static final class NameTakenException extends RuntimeException {

        NameTakenException(String name) {
            super("Name already in use: " + name);
        }
    }

    private LiveRowRules() {
    }

    /**
     * Fails if another live row has the same {@code attribute} (ignoring case and surrounding spaces).
     *
     * @param selfId         the row being saved, or null when it is new
     * @param scopeAttribute limits the rule to rows sharing this value, e.g. {@code "quiz.id"}; null for the whole table
     * @throws NameTakenException if the name is taken
     */
    public static <T extends BaseEntity> void requireUniqueName(EntityManager em, Class<T> type, String attribute,
            String value, Long selfId, String scopeAttribute, Object scopeValue) {
        String entity = em.getMetamodel().entity(type).getName();
        lock(em, entity + "." + attribute + (scopeAttribute == null ? "" : ":" + scopeValue));

        String jpql = "SELECT COUNT(e) FROM " + entity + " e WHERE e.deleted = false "
                + "AND LOWER(e." + attribute + ") = :value"
                + (selfId == null ? "" : " AND e.id <> :selfId")
                + (scopeAttribute == null ? "" : " AND e." + scopeAttribute + " = :scope");
        TypedQuery<Long> query = em.createQuery(jpql, Long.class)
                .setParameter("value", value.trim().toLowerCase(Locale.ROOT));
        if (selfId != null) {
            query.setParameter("selfId", selfId);
        }
        if (scopeAttribute != null) {
            query.setParameter("scope", scopeValue);
        }
        if (query.getSingleResult() > 0) {
            throw new NameTakenException(value);
        }
    }

    /**
     * Makes the row with this id the only active one.
     *
     * @return false (and nothing changes) if the row does not exist or is soft-deleted
     */
    public static <T extends BaseEntity & Activatable> boolean activateOnly(EntityManager em, Class<T> type, Long id) {
        lockActive(em, type);
        T target = em.find(type, id);
        if (target == null || target.isDeleted()) {
            return false;
        }
        List<T> others = em.createQuery("SELECT e FROM " + em.getMetamodel().entity(type).getName()
                + " e WHERE e.active = true AND e.id <> :id", type)
                .setParameter("id", id)
                .getResultList();
        for (T other : others) {
            other.setActive(false);
        }
        target.setActive(true);
        return true;
    }

    /** Takes the lock that guards the "one active row" rule; use before any other change to the active flag. */
    static void lockActive(EntityManager em, Class<?> type) {
        lock(em, em.getMetamodel().entity(type).getName() + ".active");
    }

    private static void lock(EntityManager em, String rule) {
        // unwrap makes EclipseLink open the database transaction now, so the lock and the queries after it
        // share one connection. It is released by the commit or rollback.
        Connection connection = em.unwrap(Connection.class);
        try (PreparedStatement statement = connection.prepareStatement("SELECT pg_advisory_xact_lock(hashtext(?))")) {
            statement.setString(1, rule);
            statement.execute();
        } catch (SQLException e) {
            throw new PersistenceException("Could not lock " + rule, e);
        }
    }
}
