package com.mycompany.lms_redukasyon.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * A "stay signed in" token. Only a SHA-256 hash of the token is stored, so a
 * leaked table cannot be used to sign in. The raw token exists only in the
 * cookie/response that was handed to the client.
 * Use {@code RefreshTokenRepository} to issue and validate these.
 */
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken extends BaseEntity {

    /** Hex SHA-256 of the raw token. */
    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /** Set when the token is used up (rotation), signed out, or revoked. */
    @Column(nullable = false)
    private boolean revoked = false;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    // No-arg constructor required by JPA
    public RefreshToken() {
    }

    public RefreshToken(String tokenHash, User user, LocalDateTime expiresAt) {
        this.tokenHash = tokenHash;
        this.user = user;
        this.expiresAt = expiresAt;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public User getUser() {
        return user;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public boolean isRevoked() {
        return revoked;
    }

    public LocalDateTime getRevokedAt() {
        return revokedAt;
    }

    public boolean isExpired() {
        return !expiresAt.isAfter(LocalDateTime.now());
    }

    /** Usable to sign in: not revoked, not expired, not soft-deleted. */
    public boolean isActive() {
        return !revoked && !isExpired() && !isDeleted();
    }

    public void revoke() {
        if (!revoked) {
            this.revoked = true;
            this.revokedAt = LocalDateTime.now();
        }
    }
}
