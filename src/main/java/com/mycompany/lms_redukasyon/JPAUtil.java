package com.mycompany.lms_redukasyon;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;

public class JPAUtil {
    // The name must exactly match the name="LMS_PU" in persistence.xml
    private static final EntityManagerFactory emf;

    static {
        // Creates the database first if it does not exist yet (see DatabaseInitializer).
        DatabaseInitializer.ensureDatabaseExists();
        emf = Persistence.createEntityManagerFactory("LMS_PU", DatabaseInitializer.connectionOverrides());
    }

    private JPAUtil() {
    }

    public static EntityManager getEntityManager() {
        return emf.createEntityManager();
    }

    public static void shutdown() {
        if (emf != null && emf.isOpen()) {
            emf.close();
        }
    }
}
