package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Role;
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
}
