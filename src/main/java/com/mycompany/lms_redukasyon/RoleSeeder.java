package com.mycompany.lms_redukasyon;

import com.mycompany.lms_redukasyon.models.Role;
import com.mycompany.lms_redukasyon.models.UserType;
import com.mycompany.lms_redukasyon.repositories.RoleRepository;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;

/**
 * On startup, makes sure every built-in role ({@link UserType}) exists, and
 * closes the JPA factory on shutdown.
 * A built-in role that was soft-deleted is left alone (restore it explicitly).
 */
@WebListener
public class RoleSeeder implements ServletContextListener {

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        RoleRepository roles = new RoleRepository();
        for (UserType type : UserType.values()) {
            if (!roles.findByNameIncludingDeleted(type.name()).isPresent()) {
                roles.save(new Role(type.name(), type.getDescription(), type.isSelfRegistrable()));
            }
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        JPAUtil.shutdown();
    }
}
