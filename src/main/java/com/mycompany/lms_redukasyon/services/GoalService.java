package com.mycompany.lms_redukasyon.services;

import com.mycompany.lms_redukasyon.models.Goal;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.GoalRepository;
import com.mycompany.lms_redukasyon.repositories.LiveRowRules;
import com.mycompany.lms_redukasyon.security.AccessRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Goals: who may do what, and what a goal must look like. Everyone signed in may read the active goal;
 * the other goals and every change need GOAL_MANAGE. Refusals are thrown as {@link ServiceException}.
 */
public class GoalService {

    private static final int MAX_NAME = 100;
    private static final int MAX_DESCRIPTION = 500;
    private static final String NOT_FOUND = "Goal not found.";

    private final GoalRepository goals = new GoalRepository();

    public boolean canManage(User user) {
        return AccessRules.can(user, PermissionType.GOAL_MANAGE);
    }

    /** Every live goal for managers, otherwise just the active one (if any). */
    public List<Goal> list(User user) {
        if (canManage(user)) {
            return goals.findAll();
        }
        List<Goal> list = new ArrayList<>();
        Optional<Goal> active = goals.findActive();
        if (active.isPresent()) {
            list.add(active.get());
        }
        return list;
    }

    public Goal get(User user, Long id) {
        Optional<Goal> goal = id == null ? Optional.<Goal>empty() : goals.findById(id);
        if (!goal.isPresent() || !(canManage(user) || goal.get().isActive())) {
            throw ServiceException.notFound(NOT_FOUND);
        }
        return goal.get();
    }

    public Goal create(User actor, String name, String description) {
        requireManage(actor);
        return save(null, name, description);
    }

    public Goal update(User actor, Long id, String name, String description) {
        requireManage(actor);
        if (id == null) {
            throw ServiceException.notFound(NOT_FOUND);
        }
        return save(id, name, description);
    }

    /** Activating a goal switches every other one off. */
    public void setActive(User actor, Long id, boolean active) {
        requireManage(actor);
        if (id == null || !(active ? goals.activate(id) : goals.deactivate(id))) {
            throw ServiceException.notFound(NOT_FOUND);
        }
    }

    public void delete(User actor, Long id) {
        requireManage(actor);
        if (id == null || !goals.softDelete(id)) {
            throw ServiceException.notFound(NOT_FOUND);
        }
    }

    private Goal save(Long id, String name, String description) {
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw ServiceException.badRequest("Give the goal a name (up to " + MAX_NAME + " characters).");
        }
        if (description.length() > MAX_DESCRIPTION) {
            throw ServiceException.badRequest("The description is too long.");
        }
        Optional<Goal> saved;
        try {
            saved = goals.saveDetails(id, name, description.isEmpty() ? null : description);
        } catch (LiveRowRules.NameTakenException e) {
            throw ServiceException.conflict("A goal with that name already exists.");
        }
        if (!saved.isPresent()) {
            throw ServiceException.notFound(NOT_FOUND);
        }
        return saved.get();
    }

    private void requireManage(User actor) {
        if (!canManage(actor)) {
            throw ServiceException.forbidden("Not allowed.");
        }
    }
}
