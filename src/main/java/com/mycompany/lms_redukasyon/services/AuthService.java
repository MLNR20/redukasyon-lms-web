package com.mycompany.lms_redukasyon.services;

import com.mycompany.lms_redukasyon.models.NotificationType;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.RefreshToken;
import com.mycompany.lms_redukasyon.models.Role;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.PasswordResetTokenRepository;
import com.mycompany.lms_redukasyon.repositories.RefreshTokenRepository;
import com.mycompany.lms_redukasyon.repositories.RoleRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.security.AccessRules;
import com.mycompany.lms_redukasyon.security.JwtService;
import com.mycompany.lms_redukasyon.security.PasswordHasher;
import jakarta.persistence.PersistenceException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Accounts and signing in: checking credentials, registration, API tokens and password reset.
 * HTTP concerns (sessions, redirects, JSON) stay in the servlets.
 */
public class AuthService {

    /** How long an API refresh token stays valid. */
    public static final int REFRESH_DAYS = 7;
    /** How long a password reset link stays valid. */
    private static final int RESET_MINUTES = 30;
    private static final int MIN_PASSWORD_LENGTH = 8;
    /** Deliberately simple: something@something.tld, no spaces. The real check is a confirmation email. */
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static final Logger LOG = Logger.getLogger(AuthService.class.getName());

    /**
     * Verified against when the username does not exist, so a wrong username and a
     * wrong password take the same time and cannot be told apart.
     */
    private static final String DUMMY_HASH = PasswordHasher.hash("not-a-real-password");

    private final UserRepository users = new UserRepository();
    private final RoleRepository roles = new RoleRepository();
    private final RefreshTokenRepository refreshTokens = new RefreshTokenRepository();
    private final PasswordResetTokenRepository resetTokens = new PasswordResetTokenRepository();

    /** A new access token and the refresh token that goes with it. */
    public static final class TokenPair {
        public final String accessToken;
        public final String refreshToken;

        private TokenPair(User user, String refreshToken) {
            this.accessToken = JwtService.issue(user.getId());
            this.refreshToken = refreshToken;
        }
    }

    // ------------------------------------------------------------------ sign in

    /** The active user with these credentials, or empty. */
    public Optional<User> authenticate(String username, String password) {
        User user = null;
        if (!username.isEmpty() && username.length() <= 50) {
            user = users.findByUsername(username).orElse(null); // active users only
        }
        boolean passwordOk = PasswordHasher.verify(password, user != null ? user.getPassword() : DUMMY_HASH);
        return user != null && passwordOk ? Optional.of(user) : Optional.<User>empty();
    }

    // ------------------------------------------------------------------ registration

    /**
     * Creates an account. The chosen role must exist, must not be soft-deleted and must be flagged
     * {@code selfRegistrable}, so nobody can sign themselves up as ADMIN.
     *
     * @throws ServiceException with the message to show on the form
     */
    public void register(String firstName, String lastName, String username, String email, String roleName,
            String password, String confirmPassword) {
        if (firstName.isEmpty() || lastName.isEmpty() || username.isEmpty()) {
            throw ServiceException.badRequest("Please fill in your name and username.");
        }
        if (firstName.length() > 100 || lastName.length() > 100 || username.length() > 50) {
            throw ServiceException.badRequest("One of the fields is too long.");
        }
        if (email.length() > 255 || !EMAIL.matcher(email).matches()) {
            throw ServiceException.badRequest("Please enter a valid email address.");
        }
        requireGoodPassword(password, confirmPassword);

        Optional<Role> role = roles.findByName(roleName);
        if (!role.isPresent() || !role.get().isSelfRegistrable()) {
            throw ServiceException.badRequest("That role is not available for registration.");
        }
        // Includes soft-deleted accounts: they still hold the unique username.
        if (users.findByUsernameIncludingDeleted(username).isPresent()) {
            throw ServiceException.conflict("That username is already taken.");
        }
        if (users.findByEmailIncludingDeleted(email).isPresent()) {
            throw ServiceException.conflict("That email is already registered.");
        }

        try {
            User created = users.save(new User(firstName, lastName, username, email, PasswordHasher.hash(password), role.get()));
            // Admins hear about it live. Plain text only; never throws.
            NotificationService.notifyAdminsQuietly(created.getId(), NotificationType.USER,
                    "New " + role.get().getName().toLowerCase() + " registered",
                    firstName + " " + lastName + " (@" + username + ") signed up as " + role.get().getName().toLowerCase() + ".",
                    null);
        } catch (PersistenceException e) {
            // e.g. two people registering the same username at the same moment
            throw ServiceException.conflict("Could not create the account. Try a different username.");
        }
    }

    // ------------------------------------------------------------------ API tokens

    public TokenPair issueTokens(String username, String password) {
        Optional<User> user = authenticate(username, password);
        if (!user.isPresent()) {
            throw ServiceException.unauthorized("Invalid username or password.");
        }
        return new TokenPair(user.get(), refreshTokens.issue(user.get(), REFRESH_DAYS));
    }

    /** Swaps a refresh token for a new pair; the old one stops working. */
    public TokenPair refreshTokens(String refreshToken) {
        Optional<RefreshToken> current = refreshTokens.findActive(refreshToken);
        // The user must still exist (not soft-deleted), otherwise the token is useless.
        User user = current.isPresent() ? users.findById(current.get().getUser().getId()).orElse(null) : null;
        Optional<String> next = user == null ? Optional.<String>empty() : refreshTokens.rotate(refreshToken, REFRESH_DAYS);
        if (user == null || !next.isPresent()) {
            throw ServiceException.unauthorized("Invalid or expired refresh token.");
        }
        return new TokenPair(user, next.get());
    }

    public boolean revokeToken(String refreshToken) {
        return refreshTokens.revoke(refreshToken);
    }

    // ------------------------------------------------------------------ password reset

    /**
     * Sends a reset link if the email belongs to an account, and does nothing otherwise, so a caller
     * cannot find out who is registered.
     *
     * <p><b>No email is sent yet:</b> the project has no mail server configured, so the reset link is written
     * to the server log instead (see {@link #deliver}).
     *
     * @param linkFor turns the raw token into the address of the reset page
     */
    public void requestPasswordReset(String email, UnaryOperator<String> linkFor) {
        Optional<User> user = users.findByEmail(email);
        if (user.isPresent()) {
            String raw = resetTokens.issue(user.get(), RESET_MINUTES);
            deliver(user.get(), linkFor.apply(raw));
        }
    }

    public boolean isResetTokenValid(String token) {
        return resetTokens.isValid(token);
    }

    /**
     * Sets the new password and signs the user out of every device.
     *
     * @return false if the link has expired or was already used
     * @throws ServiceException if the password is not acceptable
     */
    public boolean resetPassword(String token, String password, String confirmPassword) {
        requireGoodPassword(password, confirmPassword);
        return resetTokens.redeem(token, PasswordHasher.hash(password));
    }

    // ------------------------------------------------------------------ the signed-in user

    public List<PermissionType> permissionsOf(User user) {
        List<PermissionType> held = new ArrayList<>();
        for (PermissionType p : PermissionType.values()) {
            if (AccessRules.can(user, p)) {
                held.add(p);
            }
        }
        return held;
    }

    public long countActiveByRole(String roleName) {
        return users.countActiveByRoleName(roleName);
    }

    // ------------------------------------------------------------------ helpers

    private static void requireGoodPassword(String password, String confirmPassword) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw ServiceException.badRequest("Password must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        if (!password.equals(confirmPassword)) {
            throw ServiceException.badRequest("Passwords do not match.");
        }
    }

    /** Hook for sending the link. Currently logs it; swap for an email sender (e.g. Jakarta Mail) before going live. */
    private static void deliver(User user, String link) {
        LOG.log(Level.INFO, "Password reset link for {0} (valid {1} min): {2}",
                new Object[] {user.getUsername(), RESET_MINUTES, link});
    }
}
