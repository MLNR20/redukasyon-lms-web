package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.RefreshToken;
import com.mycompany.lms_redukasyon.models.User;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * Issues, validates and revokes refresh tokens. The database only ever sees a
 * hash; the raw token is returned once by {@link #issue} and must be given to
 * the client (e.g. an HttpOnly cookie).
 */
public class RefreshTokenRepository extends GenericRepository<RefreshToken> {

    private static final SecureRandom RANDOM = new SecureRandom();

    public RefreshTokenRepository() {
        super(RefreshToken.class);
    }

    /** Creates a token valid for {@code days} days and returns the RAW token (not stored). */
    public String issue(User user, int days) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        save(new RefreshToken(hash(raw), user, LocalDateTime.now().plusDays(days)));
        return raw;
    }

    /** The token if it exists and is still usable (not revoked, expired or deleted). */
    public Optional<RefreshToken> findActive(String rawToken) {
        if (rawToken == null || rawToken.isEmpty()) {
            return Optional.empty();
        }
        return findOneBy("tokenHash", hash(rawToken)).filter(RefreshToken::isActive);
    }

    /**
     * Rotation: validates {@code rawToken}, revokes it and issues a replacement
     * for the same user. Empty if the token is unknown, used, revoked or expired.
     * The returned string is the new RAW token.
     */
    public Optional<String> rotate(String rawToken, int days) {
        Optional<RefreshToken> current = findActive(rawToken);
        if (!current.isPresent()) {
            return Optional.empty();
        }
        // Revoking conditionally in the database means a token replayed twice
        // concurrently can only be exchanged once.
        if (!revokeIfActive(current.get().getId())) {
            return Optional.empty();
        }
        return Optional.of(issue(current.get().getUser(), days));
    }

    /** Signs out one device. Returns true if a live token was revoked. */
    public boolean revoke(String rawToken) {
        Optional<RefreshToken> token = findActive(rawToken);
        return token.isPresent() && revokeIfActive(token.get().getId());
    }

    /** Signs the user out everywhere (e.g. password change). Returns how many tokens were revoked. */
    public int revokeAllForUser(Long userId) {
        return inTransaction(em -> em.createQuery(
                "UPDATE RefreshToken t SET t.revoked = true, t.revokedAt = :now "
              + "WHERE t.user.id = :userId AND t.revoked = false")
                .setParameter("now", LocalDateTime.now())
                .setParameter("userId", userId)
                .executeUpdate());
    }

    /** Housekeeping: soft-deletes tokens that expired before now. Returns how many. */
    public int softDeleteExpired() {
        return inTransaction(em -> {
            List<RefreshToken> expired = em.createQuery(
                    "SELECT t FROM RefreshToken t WHERE t.deleted = false AND t.expiresAt < :now", RefreshToken.class)
                    .setParameter("now", LocalDateTime.now())
                    .getResultList();
            for (RefreshToken t : expired) {
                t.markDeleted();
            }
            return expired.size();
        });
    }

    private boolean revokeIfActive(Long id) {
        return inTransaction(em -> em.createQuery(
                "UPDATE RefreshToken t SET t.revoked = true, t.revokedAt = :now "
              + "WHERE t.id = :id AND t.revoked = false")
                .setParameter("now", LocalDateTime.now())
                .setParameter("id", id)
                .executeUpdate()) == 1;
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
