package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Permission;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public class PermissionRepository extends GenericRepository<Permission> {

    public PermissionRepository() {
        super(Permission.class);
    }

    public Optional<Permission> findByCode(String code) {
        return findOneBy("code", code);
    }

    /** The permissions with these codes (unknown codes are simply missing from the result). */
    public List<Permission> findByCodes(Collection<String> codes) {
        if (codes.isEmpty()) {
            return new java.util.ArrayList<>();
        }
        return inEntityManager(em -> em.createQuery(
                "SELECT p FROM Permission p WHERE p.deleted = false AND p.code IN :codes ORDER BY p.id", Permission.class)
                .setParameter("codes", codes)
                .getResultList());
    }
}
