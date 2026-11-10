package com.mycompany.lms_redukasyon;

import com.mycompany.lms_redukasyon.models.Role;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserType;
import com.mycompany.lms_redukasyon.repositories.RoleRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.security.PasswordHasher;

/**
 * Manual smoke test against the real database: seeds roles, saves a user,
 * soft-deletes it, checks it is hidden, then restores it.
 * Run its main(); needs SQL Server reachable as configured in persistence.xml.
 */
public class DatabaseTest {
    public static void main(String[] args) {
        try {
            RoleRepository roles = new RoleRepository();
            UserRepository users = new UserRepository();

            new RoleSeeder().contextInitialized(null);
            Role student = roles.findByName(UserType.STUDENT.name()).get();

            String username = "smoke_" + System.currentTimeMillis();
            User saved = users.save(new User("John", "Doe", username, username + "@example.com", PasswordHasher.hash("password123"), student));
            System.out.println("Saved: " + saved);

            users.softDelete(saved.getId());
            System.out.println("After soft delete, visible? " + users.findById(saved.getId()).isPresent()); // false
            System.out.println("In recycle bin? " + users.findAllDeleted().contains(users.findByIdIncludingDeleted(saved.getId()).get())); // true

            users.restore(saved.getId());
            System.out.println("After restore, visible? " + users.findById(saved.getId()).isPresent()); // true
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            JPAUtil.shutdown();
        }
    }
}
