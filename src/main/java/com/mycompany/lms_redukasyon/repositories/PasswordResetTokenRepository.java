package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.PasswordResetToken;
import com.mycompany.lms_redukasyon.models.User;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

/**
 * Issues and redeems password-reset tokens. The database only ever sees a hash; the raw token is
 * returned once by {@link #issue} and must be put in the link sent to the user.
 */
public class PasswordResetTokenRepository extends GenericRepository<PasswordResetToken> {

    private static final SecureRandom RANDOM = new SecureRandom();

    public PasswordResetTokenRepository() {
        super(PasswordResetToken.class);
    }

    /**
     * Creates a token valid for {@code minutes} minutes and returns the RAW token (not stored).
     * Any earlier unused tokens of this user are invalidated, so only the newest link works.
     */
    public String issue(User user, int minutes) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime now = LocalDateTime.now();
        inTransaction(em -> {
            em.createQuery("UPDATE PasswordResetToken t SET t.used = true, t.usedAt = :now "
                         + "WHERE t.user.id = :userId AND t.used = false")
                    .setParameter("now", now)
                    .setParameter("userId", user.getId())
                    .executeUpdate();
            em.persist(new PasswordResetToken(hash(raw), user, now.plusMinutes(minutes)));
            return null;
        });
        return raw;
    }

    /** True if the token exists, is unused, unexpired and not deleted (does not consume it). */
    public boolean isValid(String rawToken) {
        if (rawToken == null || rawToken.isEmpty()) {
            return false;
        }
        return inEntityManager(em -> {
            List<PasswordResetToken> found = em.createQuery(
                    "SELECT t FROM PasswordResetToken t WHERE t.tokenHash = :h AND t.used = false "
                  + "AND t.deleted = false AND t.expiresAt > :now", PasswordResetToken.class)
                    .setParameter("h", hash(rawToken))
                    .setParameter("now", LocalDateTime.now())
                    .setMaxResults(1)
                    .getResultList();
            return !found.isEmpty();
        });
    }

    /**
     * Redeems the token: marks it used, stores {@code newPasswordHash} on its user and signs that user
     * out everywhere (their refresh tokens are revoked), all in one transaction. Marking it used is a
     * conditional UPDATE, so a link opened twice at the same time can only succeed once.
     *
     * @return true if the password was changed; false if the token is unknown, used, expired or deleted
     */
    public boolean redeem(String rawToken, String newPasswordHash) {
        if (rawToken == null || rawToken.isEmpty()) {
            return false;
        }
        return inTransaction(em -> {
            LocalDateTime now = LocalDateTime.now();
            List<PasswordResetToken> found = em.createQuery(
                    "SELECT t FROM PasswordResetToken t WHERE t.tokenHash = :h AND t.used = false "
                  + "AND t.deleted = false AND t.expiresAt > :now", PasswordResetToken.class)
                    .setParameter("h", hash(rawToken))
                    .setParameter("now", now)
                    .setMaxResults(1)
                    .getResultList();
            if (found.isEmpty()) {
                return false;
            }
            Long tokenId = found.get(0).getId();
            Long userId = found.get(0).getUser().getId();

            int claimed = em.createQuery("UPDATE PasswordResetToken t SET t.used = true, t.usedAt = :now "
                                       + "WHERE t.id = :id AND t.used = false")
                    .setParameter("now", now)
                    .setParameter("id", tokenId)
                    .executeUpdate();
            if (claimed != 1) {
                return false;
            }
            User user = em.find(User.class, userId);
            if (user == null || user.isDeleted()) {
                return false; // account was deleted after the link was sent; the token stays used
            }
            user.setPassword(newPasswordHash);
            em.createQuery("UPDATE RefreshToken t SET t.revoked = true, t.revokedAt = :now "
                         + "WHERE t.user.id = :userId AND t.revoked = false")
                    .setParameter("now", now)
                    .setParameter("userId", userId)
                    .executeUpdate();
            return true;
        });
    }

    static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // SHA-256 is guaranteed on every JVM
        }
    }
}
