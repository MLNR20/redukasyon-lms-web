package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.User;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class UserRepository extends GenericRepository<User> {

    public UserRepository() {
        super(User.class);
    }

    /** Active user with this username. */
    public Optional<User> findByUsername(String username) {
        return findOneBy("username", username);
    }

    /** Active users holding any of the given roles, e.g. {@code "TEACHER", "ADMIN"}. */
    public List<User> findActiveByRoleNames(String... roleNames) {
        List<String> names = Arrays.asList(roleNames);
        return inEntityManager(em -> em.createQuery(
                "SELECT u FROM User u WHERE u.deleted = false AND u.role.name IN :names "
              + "ORDER BY u.firstName, u.lastName", User.class)
                .setParameter("names", names)
                .getResultList());
    }

    /** Every active user, ordered by name. Roles (and their permissions) come with each user. */
    public List<User> findAllActiveOrdered() {
        return inEntityManager(em -> em.createQuery(
                "SELECT u FROM User u WHERE u.deleted = false ORDER BY u.firstName, u.lastName, u.id", User.class)
                .getResultList());
    }

    /** Active users whose role is ADMIN or holds this permission, e.g. everybody who can own a course. */
    public List<User> findActiveByPermissionOrAdmin(String permissionCode) {
        return inEntityManager(em -> em.createQuery(
                "SELECT DISTINCT u FROM User u JOIN u.role r LEFT JOIN r.permissions p "
              + "WHERE u.deleted = false AND (r.name = 'ADMIN' OR p.code = :code) "
              + "ORDER BY u.firstName, u.lastName, u.id", User.class)
                .setParameter("code", permissionCode)
                .getResultList());
    }

    /** How many active users hold the role with this name. */
    public long countActiveByRoleName(String roleName) {
        return inEntityManager(em -> em.createQuery(
                "SELECT COUNT(u) FROM User u WHERE u.deleted = false AND u.role.name = :name", Long.class)
                .setParameter("name", roleName)
                .getSingleResult());
    }

    /** Active user with this email (emails are stored lower-case). */
    public Optional<User> findByEmail(String email) {
        return findOneBy("email", email);
    }

    /** Includes soft-deleted users; a deleted account still owns its email. */
    public Optional<User> findByEmailIncludingDeleted(String email) {
        return findOneByIncludingDeleted("email", email);
    }

    /**
     * Includes soft-deleted users. The username column is unique across all
     * rows, so a deleted account still "owns" its username.
     */
    public Optional<User> findByUsernameIncludingDeleted(String username) {
        return findOneByIncludingDeleted("username", username);
    }
}
