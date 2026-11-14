package com.mycompany.lms_redukasyon;

import com.mycompany.lms_redukasyon.models.Award;
import com.mycompany.lms_redukasyon.models.AwardCriteria;
import com.mycompany.lms_redukasyon.models.Permission;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.Role;
import com.mycompany.lms_redukasyon.models.UserType;
import com.mycompany.lms_redukasyon.repositories.AwardRepository;
import com.mycompany.lms_redukasyon.repositories.PermissionRepository;
import com.mycompany.lms_redukasyon.repositories.RoleRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;

/**
 * On startup, makes sure the reference data exists, and closes the JPA factory on shutdown:
 * <ul>
 *   <li>every {@link PermissionType} as a {@link Permission} row;</li>
 *   <li>every built-in role ({@link UserType}), flagged as a system role;</li>
 *   <li>the permissions of the built-in roles. A permission is handed to its default roles only the
 *       <i>first</i> time it is created, so changes an admin makes on the Roles page survive restarts
 *       (ADMIN is the exception: it always holds every permission, so nobody can lock themselves out);</li>
 *   <li>the default awards.</li>
 * </ul>
 * A built-in role or award that was soft-deleted is left alone (restore it explicitly).
 */
@WebListener
public class RoleSeeder implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(RoleSeeder.class.getName());

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        RoleRepository roles = new RoleRepository();
        PermissionRepository permissions = new PermissionRepository();

        // 1. Permissions. Remember which ones are new in this run.
        Map<String, Permission> byCode = new HashMap<>();
        List<String> created = new ArrayList<>();
        for (PermissionType type : PermissionType.values()) {
            Optional<Permission> existing = permissions.findOneByIncludingDeleted("code", type.name());
            if (existing.isPresent()) {
                byCode.put(type.name(), existing.get());
            } else {
                byCode.put(type.name(), permissions.save(new Permission(type)));
                created.add(type.name());
            }
        }

        // 2. Built-in roles, then 3. their permissions.
        for (UserType type : UserType.values()) {
            Optional<Role> found = roles.findByNameIncludingDeleted(type.name());
            Role role = found.isPresent() ? found.get()
                    : new Role(type.name(), type.getDescription(), type.isSelfRegistrable());
            if (role.isDeleted()) {
                continue;
            }
            boolean changed = !found.isPresent() || !role.isSystemRole();
            role.setSystemRole(true);

            boolean isAdmin = type == UserType.ADMIN;
            for (PermissionType p : PermissionType.values()) {
                boolean shouldHave = isAdmin
                        || (created.contains(p.name()) && Arrays.asList(p.getDefaultRoles()).contains(type.name()));
                if (shouldHave && !role.hasPermission(p)) {
                    role.getPermissions().add(byCode.get(p.name()));
                    changed = true;
                }
            }
            if (changed) {
                roles.save(role);
            }
        }

        try {
            seedAwards();
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not seed the default awards", e);
        }
    }

    private static void seedAwards() {
        AwardRepository awards = new AwardRepository();
        Object[][] defaults = {
            // code, name, description, icon, criteria, threshold
            {"FIRST_STEPS", "First steps", "Pass your first quiz.", "footprints", AwardCriteria.QUIZZES_PASSED, 1},
            {"QUIZ_REGULAR", "Quiz regular", "Pass 5 different quizzes.", "list-checks", AwardCriteria.QUIZZES_PASSED, 5},
            {"QUIZ_MASTER", "Quiz master", "Pass 10 different quizzes.", "trophy", AwardCriteria.QUIZZES_PASSED, 10},
            {"PERFECT_SCORE", "Perfect score", "Score every point on a quiz.", "star", AwardCriteria.PERFECT_SCORES, 1},
            {"FLAWLESS_FIVE", "Flawless five", "Score every point on 5 quiz attempts.", "sparkles", AwardCriteria.PERFECT_SCORES, 5},
            {"COURSE_COMPLETE", "Course complete", "Pass every quiz in a course.", "graduation-cap", AwardCriteria.COURSES_COMPLETED, 1},
            {"SCHOLAR", "Scholar", "Complete 3 courses.", "book-marked", AwardCriteria.COURSES_COMPLETED, 3},
            {"RISING_STAR", "Rising star", "Reach level 5.", "rocket", AwardCriteria.LEVEL_REACHED, 5},
            {"TEACHERS_PICK", "Teacher's pick", "Singled out by a teacher for great work.", "heart", AwardCriteria.MANUAL, 0}
        };
        for (Object[] d : defaults) {
            if (!awards.findByCodeIncludingDeleted((String) d[0]).isPresent()) {
                awards.save(new Award((String) d[0], (String) d[1], (String) d[2], (String) d[3],
                        (AwardCriteria) d[4], (Integer) d[5]));
            }
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        JPAUtil.shutdown();
    }
}
