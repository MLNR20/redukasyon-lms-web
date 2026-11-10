package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.JPAUtil;
import com.mycompany.lms_redukasyon.models.BaseEntity;
import com.mycompany.lms_redukasyon.util.CancellationToken;
import com.mycompany.lms_redukasyon.util.OperationCancelledException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Generic CRUD repository with <b>soft delete</b>, shared by every controller.
 *
 * <p>Nothing is ever removed from the database. {@link #softDelete(Long)} flags
 * the row ({@code deleted = true}, {@code date_deleted = now}) and every read
 * method here hides flagged rows. Use the {@code ...IncludingDeleted} /
 * {@link #findAllDeleted()} variants to see them and {@link #restore(Long)} to
 * bring one back.
 *
 * <p>Each call opens its own {@link EntityManager} and, for writes, its own
 * transaction, so a repository instance is stateless and safe to share.
 *
 * @param <T> the entity type
 */
public abstract class GenericRepository<T extends BaseEntity> {

    private final Class<T> entityClass;

    protected GenericRepository(Class<T> entityClass) {
        this.entityClass = entityClass;
    }

    // ---------------------------------------------------------------- create / update

    /** Inserts a new entity (id == null) or updates an existing one. Returns the managed copy. */
    public T save(T entity) {
        return inTransaction(em -> {
            if (entity.getId() == null) {
                em.persist(entity);
                return entity;
            }
            return em.merge(entity);
        });
    }

    // ---------------------------------------------------------------- read (active rows only)

    /** The entity with this id, unless it does not exist or has been soft-deleted. */
    public Optional<T> findById(Long id) {
        return find(id).filter(e -> !e.isDeleted());
    }

    public boolean existsById(Long id) {
        return findById(id).isPresent();
    }

    /** All active (not soft-deleted) rows. */
    public List<T> findAll() {
        return query(false, null, null, null);
    }

    /** One page of active rows, oldest first. {@code page} is zero-based. */
    public List<T> findAll(int page, int size) {
        return query(false, null, null, new int[] {page, size});
    }

    /** Same as {@link #countActive()}: soft-deleted rows are never counted here. */
    public long count() {
        return countActive();
    }

    // ---------------------------------------------------------------- bulk work that can be cancelled

    /**
     * Runs {@code action} for every active row, a batch at a time (oldest first), so a big table is never
     * loaded all at once. {@code token} is checked before every batch and every row: when it is cancelled
     * (by hand, by a timeout, ...) this throws {@link OperationCancelledException} and stops, leaving the
     * rows already handled as they are. Rows added or soft-deleted while it runs are picked up or skipped
     * consistently because paging follows the id, not an offset.
     *
     * @param batchSize rows fetched per round trip (at least 1)
     * @return how many rows were handled
     */
    public long forEachActive(int batchSize, CancellationToken token, Consumer<? super T> action) {
        final int size = Math.max(1, batchSize);
        long lastId = Long.MIN_VALUE;
        long handled = 0;
        while (true) {
            token.throwIfCancellationRequested();
            final long after = lastId;
            List<T> batch = inEntityManager(em -> em.createQuery(
                    "SELECT e FROM " + em.getMetamodel().entity(entityClass).getName()
                  + " e WHERE e.deleted = false AND e.id > :after ORDER BY e.id", entityClass)
                    .setParameter("after", after)
                    .setMaxResults(size)
                    .getResultList());
            for (T row : batch) {
                token.throwIfCancellationRequested();
                action.accept(row);
                handled++;
                lastId = row.getId();
            }
            if (batch.size() < size) {
                return handled;
            }
        }
    }

    // ---------------------------------------------------------------- totals

    /** Total of active rows only (soft-deleted ones are excluded). Use this for page totals. */
    public long countActive() {
        return countWhere(false, null, null);
    }

    /** Total of active rows whose {@code attribute} equals {@code value}. */
    public long countActiveBy(String attribute, Object value) {
        return countWhere(false, attribute, value);
    }

    /** Total of soft-deleted rows only (the size of the recycle bin). */
    public long countDeleted() {
        return inEntityManager(em -> {
            CriteriaBuilder cb = em.getCriteriaBuilder();
            CriteriaQuery<Long> cq = cb.createQuery(Long.class);
            Root<T> root = cq.from(entityClass);
            cq.select(cb.count(root)).where(cb.isTrue(root.<Boolean>get("deleted")));
            return em.createQuery(cq).getSingleResult();
        });
    }

    /** Total of every row, active and soft-deleted. */
    public long countAll() {
        return countWhere(true, null, null);
    }

    /** First active row whose {@code attribute} equals {@code value}. */
    public Optional<T> findOneBy(String attribute, Object value) {
        return firstOf(query(false, attribute, value, new int[] {0, 1}));
    }

    /** All active rows whose {@code attribute} equals {@code value}, oldest first. */
    public List<T> findAllBy(String attribute, Object value) {
        return query(false, attribute, value, null);
    }

    // ---------------------------------------------------------------- read (including soft-deleted)

    public Optional<T> findByIdIncludingDeleted(Long id) {
        return find(id);
    }

    /** First row (deleted or not) whose {@code attribute} equals {@code value}. */
    public Optional<T> findOneByIncludingDeleted(String attribute, Object value) {
        return firstOf(query(true, attribute, value, new int[] {0, 1}));
    }

    /** The "recycle bin": only soft-deleted rows. */
    public List<T> findAllDeleted() {
        return inEntityManager(em -> {
            CriteriaBuilder cb = em.getCriteriaBuilder();
            CriteriaQuery<T> cq = cb.createQuery(entityClass);
            Root<T> root = cq.from(entityClass);
            cq.select(root).where(cb.isTrue(root.<Boolean>get("deleted"))).orderBy(cb.asc(root.get("id")));
            return em.createQuery(cq).getResultList();
        });
    }

    // ---------------------------------------------------------------- soft delete / restore

    /**
     * Soft-deletes the entity.
     *
     * @return true if a row was flagged; false if it does not exist or was already deleted
     */
    public boolean softDelete(Long id) {
        return inTransaction(em -> {
            T entity = em.find(entityClass, id);
            if (entity == null || entity.isDeleted()) {
                return false;
            }
            entity.markDeleted();
            return true;
        });
    }

    /** Convenience overload for an entity you already hold. */
    public boolean softDelete(T entity) {
        return entity != null && entity.getId() != null && softDelete(entity.getId());
    }

    /**
     * Brings a soft-deleted entity back.
     *
     * @return true if a row was restored; false if it does not exist or is not deleted
     */
    public boolean restore(Long id) {
        return inTransaction(em -> {
            T entity = em.find(entityClass, id);
            if (entity == null || !entity.isDeleted()) {
                return false;
            }
            entity.markRestored();
            return true;
        });
    }

    // ---------------------------------------------------------------- internals

    private Optional<T> find(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return inEntityManager(em -> Optional.ofNullable(em.find(entityClass, id)));
    }

    private static <E> Optional<E> firstOf(List<E> list) {
        return list.isEmpty() ? Optional.<E>empty() : Optional.of(list.get(0));
    }

    /** Builds "WHERE [deleted = false] [AND attribute = value] ORDER BY id" and runs it. */
    private List<T> query(boolean includeDeleted, String attribute, Object value, int[] pageAndSize) {
        return inEntityManager(em -> {
            CriteriaBuilder cb = em.getCriteriaBuilder();
            CriteriaQuery<T> cq = cb.createQuery(entityClass);
            Root<T> root = cq.from(entityClass);
            cq.select(root).where(predicates(cb, root, includeDeleted, attribute, value))
              .orderBy(cb.asc(root.get("id")));
            TypedQuery<T> typed = em.createQuery(cq);
            if (pageAndSize != null) {
                int page = Math.max(pageAndSize[0], 0);
                int size = Math.max(pageAndSize[1], 1);
                typed.setFirstResult(page * size);
                typed.setMaxResults(size);
            }
            return typed.getResultList();
        });
    }

    private long countWhere(boolean includeDeleted, String attribute, Object value) {
        return inEntityManager(em -> {
            CriteriaBuilder cb = em.getCriteriaBuilder();
            CriteriaQuery<Long> cq = cb.createQuery(Long.class);
            Root<T> root = cq.from(entityClass);
            cq.select(cb.count(root)).where(predicates(cb, root, includeDeleted, attribute, value));
            return em.createQuery(cq).getSingleResult();
        });
    }

    private Predicate[] predicates(CriteriaBuilder cb, Root<T> root, boolean includeDeleted,
                                   String attribute, Object value) {
        java.util.List<Predicate> list = new java.util.ArrayList<>();
        if (!includeDeleted) {
            list.add(cb.isFalse(root.<Boolean>get("deleted")));
        }
        if (attribute != null) {
            list.add(cb.equal(root.get(attribute), value));
        }
        return list.toArray(new Predicate[0]);
    }

    /** Runs read-only work with a short-lived EntityManager. For subclasses' custom queries. */
    protected <R> R inEntityManager(Function<EntityManager, R> work) {
        EntityManager em = JPAUtil.getEntityManager();
        try {
            return work.apply(em);
        } finally {
            em.close();
        }
    }

    /** Runs work in a transaction (commit, or rollback on exception). For subclasses' custom writes. */
    protected <R> R inTransaction(Function<EntityManager, R> work) {
        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            R result = work.apply(em);
            tx.commit();
            return result;
        } catch (RuntimeException e) {
            if (tx.isActive()) {
                tx.rollback();
            }
            throw e;
        } finally {
            em.close();
        }
    }
}
