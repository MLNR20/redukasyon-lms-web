package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Role;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class RoleRepository extends GenericRepository<Role> {

    public RoleRepository() {
        super(Role.class);
    }

    /** Active role with this name (case as stored, i.e. upper-case). */
    public Optional<Role> findByName(String name) {
        return findOneBy("name", name);
    }

    /** Includes soft-deleted roles; use this to check a name is really free. */
    public Optional<Role> findByNameIncludingDeleted(String name) {
        return findOneByIncludingDeleted("name", name);
    }

    /** Active users per role (role id -> count). Roles nobody holds are missing from the map. */
    public Map<Long, Long> activeUserCounts() {
        List<Object[]> rows = inEntityManager(em -> em.createQuery(
                "SELECT u.role.id, COUNT(u) FROM User u WHERE u.deleted = false GROUP BY u.role.id", Object[].class)
                .getResultList());
        Map<Long, Long> map = new HashMap<>();
        for (Object[] row : rows) {
            map.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return map;
    }
}
