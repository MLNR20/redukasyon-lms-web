package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.ModuleContent;
import java.util.List;

public class ModuleContentRepository extends GenericRepository<ModuleContent> {

    public ModuleContentRepository() {
        super(ModuleContent.class);
    }

    /** The active (not soft-deleted) contents of a module, in module order. */
    public List<ModuleContent> findByModule(Long moduleId) {
        return inEntityManager(em -> em.createQuery(
                "SELECT c FROM ModuleContent c WHERE c.deleted = false AND c.module.id = :moduleId "
              + "ORDER BY c.position, c.id", ModuleContent.class)
                .setParameter("moduleId", moduleId)
                .getResultList());
    }

    /** The position a new content item should take: one after the last active one (1 for the first). */
    public int nextPosition(Long moduleId) {
        Integer max = inEntityManager(em -> em.createQuery(
                "SELECT MAX(c.position) FROM ModuleContent c WHERE c.deleted = false AND c.module.id = :moduleId",
                Integer.class)
                .setParameter("moduleId", moduleId)
                .getSingleResult());
        return max == null ? 1 : max + 1;
    }
}
