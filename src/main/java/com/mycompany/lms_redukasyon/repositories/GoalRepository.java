package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Goal;
import java.util.Optional;

public class GoalRepository extends GenericRepository<Goal> {

    public GoalRepository() {
        super(Goal.class);
    }

    /**
     * Creates (id null) or renames/redescribes a goal. Whether it is active is never changed here.
     *
     * @return the saved goal, or empty if {@code id} is not a live goal
     * @throws LiveRowRules.NameTakenException if another live goal has the name
     */
    public Optional<Goal> saveDetails(Long id, String name, String description) {
        return inTransaction(em -> {
            LiveRowRules.requireUniqueName(em, Goal.class, "name", name, id, null, null);
            // Changing the row read here (not a copy read earlier) keeps a concurrent activation intact.
            Goal goal = id == null ? new Goal() : em.find(Goal.class, id);
            if (goal == null || goal.isDeleted()) {
                return Optional.<Goal>empty();
            }
            goal.setName(name);
            goal.setDescription(description);
            if (id == null) {
                em.persist(goal);
            }
            return Optional.of(goal);
        });
    }

    /** Makes this goal the only active one. False if it is not a live goal. */
    public boolean activate(Long id) {
        return inTransaction(em -> LiveRowRules.activateOnly(em, Goal.class, id));
    }

    /** Switches this goal off, leaving no active goal if it was the one. False if it is not a live goal. */
    public boolean deactivate(Long id) {
        return inTransaction(em -> {
            LiveRowRules.lockActive(em, Goal.class);
            Goal goal = em.find(Goal.class, id);
            if (goal == null || goal.isDeleted()) {
                return false;
            }
            goal.setActive(false);
            return true;
        });
    }

    public Optional<Goal> findActive() {
        return findOneBy("active", true);
    }

    /** A deleted goal is also switched off, so restoring it can never produce a second active goal. */
    @Override
    public boolean softDelete(Long id) {
        return inTransaction(em -> {
            LiveRowRules.lockActive(em, Goal.class);
            Goal goal = em.find(Goal.class, id);
            if (goal == null || goal.isDeleted()) {
                return false;
            }
            goal.setActive(false);
            goal.markDeleted();
            return true;
        });
    }
}
