package com.mycompany.lms_redukasyon.services;

import com.mycompany.lms_redukasyon.models.Course;
import com.mycompany.lms_redukasyon.models.CourseStatus;
import com.mycompany.lms_redukasyon.models.NotificationType;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.CourseCoverRepository;
import com.mycompany.lms_redukasyon.repositories.CourseRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.security.AccessRules;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Courses. Every course belongs to a teacher (the owner). Refusals are thrown as {@link ServiceException}.
 * <ul>
 *   <li>Admins see and change every course; students see published courses only;
 *       teachers see published courses plus their own drafts.</li>
 *   <li>Teachers and admins may create. New courses belong to the creator.</li>
 *   <li>Edit/delete: the owning teacher or an admin. A course you cannot see is "not found", not "forbidden".</li>
 *   <li>Only an admin may hand a course to another teacher.</li>
 * </ul>
 */
public class CourseService {

    private static final int MAX_TITLE = 200;
    private static final int MAX_DESCRIPTION = 100_000;

    private final CourseRepository courses = new CourseRepository();
    private final CourseCoverRepository covers = new CourseCoverRepository();
    private final UserRepository users = new UserRepository();

    /** What a create or update asks for. */
    public static final class CourseForm {
        private final String title;
        private final String description;
        private final boolean published;
        private final CourseStatus status;
        private final boolean reassign;
        private final Long teacherId;

        /**
         * @param status    null if the submitted value is not a status
         * @param reassign  whether an owner was submitted at all
         * @param teacherId that owner, or null if the submitted value is not an id
         */
        public CourseForm(String title, String description, boolean published, CourseStatus status,
                boolean reassign, Long teacherId) {
            this.title = title;
            this.description = description;
            this.published = published;
            this.status = status;
            this.reassign = reassign;
            this.teacherId = teacherId;
        }
    }

    // ------------------------------------------------------------------ read

    /** What the viewer may see. */
    public List<Course> list(User viewer) {
        return AccessRules.can(viewer, PermissionType.COURSE_VIEW_ALL)
                ? courses.findAll() : courses.findVisibleTo(viewer.getId());
    }

    public Course get(User viewer, Long id) {
        Optional<Course> found = id == null ? Optional.<Course>empty() : courses.findById(id);
        if (!found.isPresent() || !AccessRules.canView(viewer, found.get())) {
            throw ServiceException.notFound("Course not found.");
        }
        return found.get();
    }

    /** Changes whenever the cover image does; null if the course has none. */
    public Long coverVersion(Long courseId) {
        return covers.versionOf(courseId);
    }

    public Map<Long, Long> coverVersions() {
        return covers.versionsByCourse();
    }

    // ------------------------------------------------------------------ create / update / delete

    public Course create(User actor, CourseForm form) {
        requireCreator(actor);
        Course course = new Course();
        course.setTeacher(actor); // the creator owns it
        return save(actor, course, form);
    }

    public Course update(User actor, Long id, CourseForm form) {
        requireCreator(actor);
        Course course = get(actor, id);
        if (!AccessRules.canEdit(actor, course)) {
            throw ServiceException.forbidden("You can only edit your own courses.");
        }
        return save(actor, course, form);
    }

    public void delete(User actor, Long id) {
        Course course = get(actor, id);
        if (!AccessRules.canEdit(actor, course)) {
            throw ServiceException.forbidden("You can only delete your own courses.");
        }
        courses.softDelete(course);
    }

    // ------------------------------------------------------------------ helpers

    private void requireCreator(User actor) {
        if (!AccessRules.isManager(actor)) {
            throw ServiceException.forbidden("Not allowed.");
        }
    }

    private Course save(User actor, Course course, CourseForm form) {
        if (form.title.isEmpty()) {
            throw ServiceException.badRequest("Please enter a title.");
        }
        if (form.title.length() > MAX_TITLE) {
            throw ServiceException.badRequest("The title is too long (max " + MAX_TITLE + " characters).");
        }
        if (form.description != null && form.description.length() > MAX_DESCRIPTION) {
            throw ServiceException.badRequest("The description is too long.");
        }
        if (form.status == null) {
            throw ServiceException.badRequest("Unknown status.");
        }
        if (form.published && form.status == CourseStatus.ARCHIVED) {
            throw ServiceException.badRequest("An archived course cannot be published.");
        }

        final Long previousOwnerId = course.getTeacher().getId();
        final boolean wasPublished = course.getId() != null && course.isPublished();
        if (form.reassign) {
            reassign(actor, course, form.teacherId);
        }

        course.setTitle(form.title);
        course.setDescription(form.description); // sanitized inside the entity
        course.setPublished(form.published);
        course.setStatus(form.status);
        Course saved = courses.save(course);
        notifyAboutChanges(actor, saved, previousOwnerId, wasPublished);
        return saved;
    }

    /** Changing the owner: admins only, and only to an active teacher/admin. */
    private void reassign(User actor, Course course, Long teacherId) {
        if (!AccessRules.can(actor, PermissionType.COURSE_MANAGE_ANY)) {
            if (teacherId == null || !teacherId.equals(course.getTeacher().getId())) {
                throw ServiceException.forbidden("Only an admin can assign a course to another teacher.");
            }
            return;
        }
        User newOwner = teacherId == null ? null : users.findById(teacherId).orElse(null);
        if (newOwner == null || !AccessRules.isManager(newOwner)) {
            throw ServiceException.badRequest("Choose an existing teacher.");
        }
        course.setTeacher(newOwner);
    }

    /** Live notifications for the two events people care about. Never throws (see NotificationService). */
    private static void notifyAboutChanges(User actor, Course saved, Long previousOwnerId, boolean wasPublished) {
        String link = "course.html?id=" + saved.getId();
        Long ownerId = saved.getTeacher().getId();
        String actorName = actor.getFirstName() + " " + actor.getLastName();

        if (!ownerId.equals(previousOwnerId) && !ownerId.equals(actor.getId())) {
            NotificationService.notifyUserQuietly(ownerId, NotificationType.COURSE, "Course assigned to you",
                    actorName + " assigned you the course \"" + saved.getTitle() + "\".", link);
        }
        if (saved.isPublished() && !wasPublished) {
            NotificationService.notifyAdminsQuietly(actor.getId(), NotificationType.COURSE, "Course published",
                    actorName + " published \"" + saved.getTitle() + "\".", link);
        }
    }
}
