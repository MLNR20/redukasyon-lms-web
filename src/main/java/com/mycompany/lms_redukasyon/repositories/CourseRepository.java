package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Course;
import com.mycompany.lms_redukasyon.models.CourseStatus;
import java.util.List;

public class CourseRepository extends GenericRepository<Course> {

    public CourseRepository() {
        super(Course.class);
    }

    /** Active (not soft-deleted) courses students may see. */
    public List<Course> findPublished() {
        return findAllBy("published", Boolean.TRUE);
    }

    public List<Course> findByStatus(CourseStatus status) {
        return findAllBy("status", status);
    }

    /** Everything a non-admin may see: published courses plus their own drafts. */
    public List<Course> findVisibleTo(Long userId) {
        return inEntityManager(em -> em.createQuery(
                "SELECT c FROM Course c WHERE c.deleted = false AND (c.published = true OR c.teacher.id = :userId) "
              + "ORDER BY c.id", Course.class)
                .setParameter("userId", userId)
                .getResultList());
    }
}
