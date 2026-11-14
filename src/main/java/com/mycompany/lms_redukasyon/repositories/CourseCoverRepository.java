package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.CourseCover;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class CourseCoverRepository extends GenericRepository<CourseCover> {

    public CourseCoverRepository() {
        super(CourseCover.class);
    }

    /** The cover row for a course, soft-deleted or not (there is at most one row per course). */
    public Optional<CourseCover> findByCourseIncludingDeleted(Long courseId) {
        List<CourseCover> list = inEntityManager(em -> em.createQuery(
                "SELECT c FROM CourseCover c WHERE c.course.id = :courseId", CourseCover.class)
                .setParameter("courseId", courseId)
                .setMaxResults(1)
                .getResultList());
        return list.isEmpty() ? Optional.<CourseCover>empty() : Optional.of(list.get(0));
    }

    /** The live cover of a course, or empty when it has none. */
    public Optional<CourseCover> findActiveByCourse(Long courseId) {
        return findByCourseIncludingDeleted(courseId).filter(c -> !c.isDeleted());
    }

    /**
     * Courses that have a cover, with a version number that changes when the image does (course id -> version).
     * Reads only the timestamp, never the image bytes. The page puts it in the image URL so a replaced
     * cover is not served from the browser cache.
     */
    public Map<Long, Long> versionsByCourse() {
        List<Object[]> rows = inEntityManager(em -> em.createQuery(
                "SELECT c.course.id, c.dateUpdated FROM CourseCover c WHERE c.deleted = false", Object[].class)
                .getResultList());
        Map<Long, Long> map = new HashMap<>();
        for (Object[] row : rows) {
            map.put(((Number) row[0]).longValue(), version(row[1]));
        }
        return map;
    }

    /** The version of one course's cover (see {@link #versionsByCourse()}), or null when it has none. */
    public Long versionOf(Long courseId) {
        List<Object> rows = inEntityManager(em -> em.createQuery(
                "SELECT c.dateUpdated FROM CourseCover c WHERE c.deleted = false AND c.course.id = :courseId", Object.class)
                .setParameter("courseId", courseId)
                .setMaxResults(1)
                .getResultList());
        return rows.isEmpty() ? null : version(rows.get(0));
    }

    private static Long version(Object dateUpdated) {
        if (dateUpdated instanceof java.time.LocalDateTime) {
            return ((java.time.LocalDateTime) dateUpdated).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        }
        if (dateUpdated instanceof java.util.Date) {
            return ((java.util.Date) dateUpdated).getTime();
        }
        return 0L;
    }
}
