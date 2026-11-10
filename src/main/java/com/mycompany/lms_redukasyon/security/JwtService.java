package com.mycompany.lms_redukasyon.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.OptionalLong;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Minimal JWT (HS256) support for API access, using only the JDK.
 *
 * <p>The token carries only the user id ({@code sub}), issue time and expiry. The user's
 * role is NOT in the token: it is read from the database on every request, so a demoted
 * or deleted user loses access immediately instead of when the token expires.
 *
 * <p>Verification is strict: only the exact header {@code {"alg":"HS256","typ":"JWT"}}
 * is accepted (so "alg":"none" and algorithm-swap tricks fail), the signature is compared
 * in constant time, and the token must not be expired.
 *
 * <p>Secret: set the {@code LMS_JWT_SECRET} environment variable (or the
 * {@code lms.jwt.secret} system property) to at least 32 characters. Without it a random
 * secret is generated at startup, which is safe but invalidates every token on restart
 * (and breaks when more than one server instance runs).
 */
public final class JwtService {

    /** Lifetime of an access token. Short on purpose; clients renew with a refresh token. */
    public static final long ACCESS_TOKEN_SECONDS = 15 * 60;

    private static final Logger LOG = Logger.getLogger(JwtService.class.getName());
    private static final int MIN_SECRET_LENGTH = 32;

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();
    private static final String HEADER = B64.encodeToString(
            "{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
    private static final Pattern SUB = Pattern.compile("\"sub\":\"(\\d{1,18})\"");
    private static final Pattern EXP = Pattern.compile("\"exp\":(\\d{1,12})");

    private static final byte[] SECRET = loadSecret();

    private JwtService() {
    }

    /** A signed access token for this user, valid for {@link #ACCESS_TOKEN_SECONDS}. */
    public static String issue(long userId) {
        return issue(userId, ACCESS_TOKEN_SECONDS);
    }

    /** Same, with an explicit lifetime in seconds (negative = already expired; useful in tests). */
    public static String issue(long userId, long ttlSeconds) {
        long now = System.currentTimeMillis() / 1000;
        String payload = "{\"sub\":\"" + userId + "\",\"iat\":" + now + ",\"exp\":" + (now + ttlSeconds) + "}";
        String signingInput = HEADER + "." + B64.encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return signingInput + "." + B64.encodeToString(hmac(signingInput));
    }

    /**
     * @return the user id inside a valid, unexpired token; empty for anything else
     *         (malformed, wrong algorithm, bad signature, expired).
     */
    public static OptionalLong verify(String token) {
        if (token == null || token.length() > 2048) {
            return OptionalLong.empty();
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3 || !HEADER.equals(parts[0])) {
            return OptionalLong.empty();
        }
        try {
            byte[] given = B64D.decode(parts[2]);
            byte[] expected = hmac(parts[0] + "." + parts[1]);
            if (!MessageDigest.isEqual(given, expected)) {
                return OptionalLong.empty();
            }
            // The signature is valid, so the payload is exactly what we issued.
            String payload = new String(B64D.decode(parts[1]), StandardCharsets.UTF_8);
            Matcher sub = SUB.matcher(payload);
            Matcher exp = EXP.matcher(payload);
            if (!sub.find() || !exp.find()) {
                return OptionalLong.empty();
            }
            if (System.currentTimeMillis() / 1000 >= Long.parseLong(exp.group(1))) {
                return OptionalLong.empty();
            }
            return OptionalLong.of(Long.parseLong(sub.group(1)));
        } catch (IllegalArgumentException e) { // bad base64 / number
            return OptionalLong.empty();
        }
    }

    private static byte[] hmac(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    private static byte[] loadSecret() {
        String configured = System.getenv("LMS_JWT_SECRET");
        if (configured == null || configured.isEmpty()) {
            configured = System.getProperty("lms.jwt.secret");
        }
        if (configured != null && configured.length() >= MIN_SECRET_LENGTH) {
            return configured.getBytes(StandardCharsets.UTF_8);
        }
        LOG.warning(configured == null || configured.isEmpty()
                ? "LMS_JWT_SECRET is not set: using a random secret, API tokens stop working on restart."
                : "LMS_JWT_SECRET is shorter than " + MIN_SECRET_LENGTH + " characters: ignoring it and using a random secret.");
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        return random;
    }
}
