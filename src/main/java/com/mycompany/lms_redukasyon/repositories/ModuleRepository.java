package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Module;
import java.util.List;

public class ModuleRepository extends GenericRepository<Module> {

    public ModuleRepository() {
        super(Module.class);
    }

    /** The active (not soft-deleted) modules of a course, in course order. */
    public List<Module> findByCourse(Long courseId) {
        return inEntityManager(em -> em.createQuery(
                "SELECT m FROM Module m WHERE m.deleted = false AND m.course.id = :courseId "
              + "ORDER BY m.position, m.id", Module.class)
                .setParameter("courseId", courseId)
                .getResultList());
    }

    /** The position a new module should take: one after the last active module (1 for the first). */
    public int nextPosition(Long courseId) {
        Integer max = inEntityManager(em -> em.createQuery(
                "SELECT MAX(m.position) FROM Module m WHERE m.deleted = false AND m.course.id = :courseId",
                Integer.class)
                .setParameter("courseId", courseId)
                .getSingleResult());
        return max == null ? 1 : max + 1;
    }
}
